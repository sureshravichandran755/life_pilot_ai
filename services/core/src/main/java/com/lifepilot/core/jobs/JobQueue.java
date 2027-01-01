package com.lifepilot.core.jobs;

import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Adds jobs in the current transaction, so a job exists only if that transaction succeeds. */
@Component
public class JobQueue {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JobQueue(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void add(String type, Job job) {
        jdbc.sql(
                        """
                        INSERT INTO jobs (type, user_id, payload, trace_id)
                        VALUES (:type, :user, CAST(:payload AS jsonb), :trace)
                        """)
                .param("type", type)
                .param("user", job.userId())
                .param("payload", json.writeValueAsString(job.payload()))
                .param("trace", MDC.get("traceId"))
                .update();
    }

    /** True until the job has finished, including while it runs and after it failed for good. */
    public boolean contains(String type, Job job) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (SELECT 1 FROM jobs
                                       WHERE type = :type AND user_id = :user
                                         AND payload = CAST(:payload AS jsonb))
                        """)
                .param("type", type)
                .param("user", job.userId())
                .param("payload", json.writeValueAsString(job.payload()))
                .query(Boolean.class)
                .single();
    }
}
