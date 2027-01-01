package com.lifepilot.core.jobs.internal;

import com.lifepilot.core.jobs.Job;
import com.lifepilot.core.jobs.JobHandler;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
class JobRunner {

    private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

    private record Claim(
            long id, String type, UUID userId, String payload, int attempts, String traceId) {}

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final JobProperties properties;
    private final Map<String, JobHandler> handlers;

    JobRunner(
            JdbcClient jdbc, JsonMapper json, JobProperties properties, List<JobHandler> handlers) {
        this.jdbc = jdbc;
        this.json = json;
        this.properties = properties;
        this.handlers =
                handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
    }

    @Scheduled(fixedDelayString = "${lifepilot.jobs.poll-interval}")
    void runWaitingJobs() {
        try {
            for (var claim = claim(); claim.isPresent(); claim = claim()) {
                run(claim.get());
            }
        } catch (DataAccessException | TransactionException e) {
            log.warn("jobs are paused, database error: {}", e.getClass().getSimpleName());
        }
    }

    /** Several instances can run this at once. Each job goes to one of them. */
    private Optional<Claim> claim() {
        return jdbc.sql(
                        """
                        UPDATE jobs
                        SET attempts = attempts + 1,
                            run_after = now() + make_interval(secs => :lease)
                        WHERE id = (SELECT id FROM jobs
                                    WHERE state = 'waiting' AND run_after <= now()
                                    ORDER BY run_after LIMIT 1 FOR UPDATE SKIP LOCKED)
                        RETURNING id, type, user_id, payload::text AS payload, attempts, trace_id
                        """)
                .param("lease", seconds(properties.lease()))
                .query((row, n) ->
                        new Claim(
                                row.getLong("id"),
                                row.getString("type"),
                                row.getObject("user_id", UUID.class),
                                row.getString("payload"),
                                row.getInt("attempts"),
                                row.getString("trace_id")))
                .optional();
    }

    private void run(Claim claim) {
        // Connects the job's log lines and audit entries to the request that created it.
        MDC.put("traceId", claim.traceId());
        try {
            var payload =
                    json.readValue(claim.payload(), new TypeReference<Map<String, String>>() {});
            var handler = handlers.get(claim.type());
            if (handler == null) {
                throw new IllegalStateException("no handler for this job type");
            }
            handler.handle(new Job(claim.userId(), payload));
            // Finished jobs are removed, so nothing here keeps pointing to a deleted user.
            jdbc.sql("DELETE FROM jobs WHERE id = :id").param("id", claim.id()).update();
            log.info("job {} finished: {}", claim.id(), claim.type());
        } catch (RuntimeException e) {
            fail(claim, e);
        } finally {
            MDC.remove("traceId");
        }
    }

    private void fail(Claim claim, RuntimeException e) {
        // The message may contain personal data, so only the type is kept.
        String error = e.getClass().getSimpleName();
        boolean last = claim.attempts() >= properties.maxAttempts();
        jdbc.sql(
                        """
                        UPDATE jobs SET state = :state, last_error = :error,
                            run_after = now() + make_interval(secs => :delay)
                        WHERE id = :id
                        """)
                .param("state", last ? "failed" : "waiting")
                .param("error", error)
                .param("delay", seconds(retryDelay(claim.attempts())))
                .param("id", claim.id())
                .update();
        if (last) {
            log.error("job {} failed permanently: {} ({})", claim.id(), claim.type(), error);
        } else {
            log.warn("job {} will be retried: {} ({})", claim.id(), claim.type(), error);
        }
    }

    private Duration retryDelay(int attempts) {
        var delay = properties.firstRetry().multipliedBy(1L << Math.min(attempts - 1, 20));
        return delay.compareTo(properties.maxRetry()) < 0 ? delay : properties.maxRetry();
    }

    private static double seconds(Duration duration) {
        return duration.toMillis() / 1000.0;
    }
}
