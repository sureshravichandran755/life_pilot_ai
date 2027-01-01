package com.lifepilot.core.audit;

import com.lifepilot.core.userdata.UserTransactions;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Adds to and reads the audit trail. The action and detail are fixed codes. They must never contain
 * health values, message text, tokens or email addresses.
 */
@Component
public class AuditLog {

    private final JdbcClient jdbc;
    private final UserTransactions transactions;

    AuditLog(JdbcClient jdbc, UserTransactions transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    /** Something the user did. Saved together with the current transaction. */
    public void userDid(UUID userId, String action, String detail) {
        transactions.run(userId, () -> insert(userId, "user", action, detail, "done"));
    }

    /** Something the system did for the user, such as a background job. */
    public void systemDid(UUID userId, String action, String detail) {
        transactions.run(userId, () -> insert(userId, "system", action, detail, "done"));
    }

    /** A refused request. Saved even though the request itself fails. */
    public void refused(UUID userId, String action, String detail) {
        transactions.runSeparately(userId, () -> insert(userId, "user", action, detail, "refused"));
    }

    /** Newest first. */
    public List<AuditEntry> page(UUID userId, long beforeId, int limit) {
        return transactions.call(
                userId,
                () ->
                        jdbc.sql(
                                        """
                                        SELECT id, action, detail, result, trace_id, at
                                        FROM audit_events WHERE id < :before
                                        ORDER BY id DESC LIMIT :limit
                                        """)
                                .param("before", beforeId)
                                .param("limit", limit)
                                .query((row, n) ->
                                        new AuditEntry(
                                                row.getLong("id"),
                                                row.getString("action"),
                                                row.getString("detail"),
                                                row.getString("result"),
                                                row.getString("trace_id"),
                                                row.getObject("at", OffsetDateTime.class)
                                                        .toInstant()))
                                .list());
    }

    public int countSince(UUID userId, String action, Instant since) {
        return transactions.call(
                userId,
                () ->
                        jdbc.sql(
                                        """
                                        SELECT count(*) FROM audit_events
                                        WHERE action = :action AND result = 'done' AND at >= :since
                                        """)
                                .param("action", action)
                                .param("since", since.atOffset(ZoneOffset.UTC))
                                .query(Integer.class)
                                .single());
    }

    private void insert(UUID userId, String actor, String action, String detail, String result) {
        jdbc.sql(
                        """
                        INSERT INTO audit_events (user_id, actor, action, detail, result, trace_id)
                        VALUES (:user, :actor, :action, :detail, :result, :trace)
                        """)
                .param("user", userId)
                .param("actor", actor)
                .param("action", action)
                .param("detail", detail)
                .param("result", result)
                .param("trace", MDC.get("traceId"))
                .update();
    }
}
