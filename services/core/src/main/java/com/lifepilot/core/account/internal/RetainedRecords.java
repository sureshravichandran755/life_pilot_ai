package com.lifepilot.core.account.internal;

import com.lifepilot.core.userdata.PersonalData;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The locked copy. Core can add to it and remove expired records, but the database hides it. */
@Component
class RetainedRecords {

    private static final Logger log = LoggerFactory.getLogger(RetainedRecords.class);

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final RetentionProperties retention;

    RetainedRecords(JdbcClient jdbc, JsonMapper json, RetentionProperties retention) {
        this.jdbc = jdbc;
        this.json = json;
        this.retention = retention;
    }

    /** Copies the types that the settings say to keep. Runs inside the user's transaction. */
    void copy(UUID userId, List<PersonalData> types, Instant eraseAfter) {
        for (var data : types) {
            if (retention.rule(data.name()) != RetentionProperties.Rule.COPY) {
                continue;
            }
            var content = data.export(userId);
            if (content == null) {
                continue;
            }
            jdbc.sql(
                            """
                            INSERT INTO retained_records
                                (user_id, data_type, content, erase_after)
                            VALUES (:user, :type, CAST(:content AS jsonb), :eraseAfter)
                            """)
                    .param("user", userId)
                    .param("type", data.name())
                    .param("content", json.writeValueAsString(content))
                    .param("eraseAfter", eraseAfter.atOffset(ZoneOffset.UTC))
                    .update();
        }
    }

    /** Runs shortly after every start and then daily, so a missed day is made up. */
    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "P1D")
    void eraseExpired() {
        try {
            var erased = jdbc.sql("SELECT * FROM erase_expired_records()").query().singleRow();
            log.info(
                    "erased {} expired records and {} old audit entries",
                    erased.get("retained"),
                    erased.get("audit"));
        } catch (DataAccessException e) {
            log.error("could not erase expired records: {}", e.getClass().getSimpleName());
        }
    }
}
