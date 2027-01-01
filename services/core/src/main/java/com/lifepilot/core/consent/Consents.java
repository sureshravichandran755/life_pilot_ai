package com.lifepilot.core.consent;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.system.ProblemException;
import com.lifepilot.core.userdata.UserTransactions;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** A history of decisions that is only ever added to. The newest one for a purpose counts. */
@Component
public class Consents {

    private final JdbcClient jdbc;
    private final UserTransactions transactions;
    private final Notices notices;
    private final AuditLog audit;

    Consents(JdbcClient jdbc, UserTransactions transactions, Notices notices, AuditLog audit) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.notices = notices;
        this.audit = audit;
    }

    public void grant(UUID userId, String purpose, String noticeVersion, String language) {
        var notice =
                notices.ifCurrent(purpose, noticeVersion, language)
                        .orElseThrow(() ->
                                new ProblemException(
                                        HttpStatus.CONFLICT,
                                        "notice-outdated",
                                        "Show the current notice and ask again"));
        transactions.run(
                userId,
                () -> {
                    add(userId, purpose, notice.number(), language, true);
                    audit.userDid(userId, "consent.granted", purpose);
                });
    }

    /**
     * Withdraws consent under the notice it was given for.
     *
     * @return false if there was no consent to withdraw
     */
    boolean withdraw(UUID userId, String purpose) {
        return transactions.call(
                userId,
                () -> {
                    var latest =
                            jdbc.sql(
                                            """
                                            SELECT notice_number, language, granted
                                            FROM consent_events WHERE purpose = :purpose
                                            ORDER BY id DESC LIMIT 1
                                            """)
                                    .param("purpose", purpose)
                                    .query()
                                    .listOfRows();
                    if (latest.isEmpty() || !(Boolean) latest.getFirst().get("granted")) {
                        return false;
                    }
                    var consent = latest.getFirst();
                    add(
                            userId,
                            purpose,
                            (Integer) consent.get("notice_number"),
                            (String) consent.get("language"),
                            false);
                    audit.userDid(userId, "consent.withdrawn", purpose);
                    return true;
                });
    }

    /** One entry for every purpose that has a notice, decided or not. */
    public List<ConsentState> current(UUID userId) {
        return transactions.call(
                userId,
                () ->
                        jdbc.sql(
                                        """
                                        SELECT n.purpose, e.granted, e.notice_number, e.decided_at,
                                               e.notice_number < n.required AS outdated
                                        FROM (SELECT purpose,
                                                     max(number) FILTER (WHERE needs_new_consent)
                                                         AS required
                                              FROM notices GROUP BY purpose) n
                                        LEFT JOIN LATERAL (
                                            SELECT granted, notice_number, decided_at
                                            FROM consent_events
                                            WHERE user_id = :user AND purpose = n.purpose
                                            ORDER BY id DESC LIMIT 1) e ON true
                                        ORDER BY n.purpose
                                        """)
                                .param("user", userId)
                                .query(Consents::state)
                                .list());
    }

    public List<ConsentEvent> history(UUID userId) {
        return transactions.call(
                userId,
                () ->
                        jdbc.sql(
                                        """
                                        SELECT purpose, granted, notice_number, language, decided_at
                                        FROM consent_events WHERE user_id = :user ORDER BY id DESC
                                        """)
                                .param("user", userId)
                                .query((row, n) ->
                                        new ConsentEvent(
                                                row.getString("purpose"),
                                                row.getBoolean("granted"),
                                                Notices.version(
                                                        row.getString("purpose"),
                                                        row.getInt("notice_number")),
                                                row.getString("language"),
                                                instant(row)))
                                .list());
    }

    private void add(UUID userId, String purpose, int number, String language, boolean granted) {
        jdbc.sql(
                        """
                        INSERT INTO consent_events
                            (user_id, purpose, notice_number, language, granted)
                        VALUES (:user, :purpose, :number, :language, :granted)
                        """)
                .param("user", userId)
                .param("purpose", purpose)
                .param("number", number)
                .param("language", language)
                .param("granted", granted)
                .update();
    }

    private static ConsentState state(ResultSet row, int n) throws SQLException {
        var purpose = row.getString("purpose");
        if (row.getObject("granted") == null) {
            return new ConsentState(purpose, false, null, null, false);
        }
        boolean granted = row.getBoolean("granted");
        return new ConsentState(
                purpose,
                granted,
                Notices.version(purpose, row.getInt("notice_number")),
                instant(row),
                granted && row.getBoolean("outdated"));
    }

    private static Instant instant(ResultSet row) throws SQLException {
        return row.getObject("decided_at", OffsetDateTime.class).toInstant();
    }
}
