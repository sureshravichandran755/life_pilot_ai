package com.lifepilot.core.identity;

import com.lifepilot.core.userdata.UserTransactions;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** User records. The email address is not here, it stays in Keycloak. */
@Component
public class Users {

    private final JdbcClient jdbc;
    private final UserTransactions transactions;

    Users(JdbcClient jdbc, UserTransactions transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    public Optional<User> find(String keycloakId) {
        return jdbc.sql("SELECT id, status, created_at FROM find_user(:keycloakId)")
                .param("keycloakId", keycloakId)
                .query((row, n) ->
                        new User(
                                row.getObject("id", UUID.class),
                                row.getString("status").equals("active"),
                                row.getObject("created_at", OffsetDateTime.class).toInstant()))
                .optional();
    }

    /** The caller has confirmed that the user is an adult. */
    public void add(UUID id, String keycloakId) {
        transactions.run(
                id,
                () ->
                        jdbc.sql(
                                        """
                                        INSERT INTO users (id, keycloak_id, adult_confirmed_at)
                                        VALUES (:id, :keycloakId, now())
                                        """)
                                .param("id", id)
                                .param("keycloakId", keycloakId)
                                .update());
    }

    /**
     * Locks the user's record until the transaction ends, so that two requests cannot both pass the
     * same check. Other transactions can still add rows that refer to the user, such as a refused
     * request in the audit trail.
     *
     * @return false if the user is no longer active
     */
    public boolean lockIfActive(UUID id) {
        return transactions.call(
                id,
                () ->
                        jdbc.sql("SELECT status FROM users WHERE id = :id FOR NO KEY UPDATE")
                                .param("id", id)
                                .query(String.class)
                                .optional()
                                .filter("active"::equals)
                                .isPresent());
    }

    /** Makes lockIfActive in other transactions wait until this transaction ends. */
    public void holdRecord(UUID id) {
        transactions.run(
                id,
                () ->
                        jdbc.sql("SELECT id FROM users WHERE id = :id FOR SHARE")
                                .param("id", id)
                                .query(UUID.class)
                                .optional());
    }

    /** From now on, every request by this user is refused. */
    public void startDeletion(UUID id) {
        transactions.run(
                id,
                () ->
                        jdbc.sql("UPDATE users SET status = 'deleting' WHERE id = :id")
                                .param("id", id)
                                .update());
    }

    public boolean exists(UUID id) {
        return transactions.call(
                id,
                () ->
                        jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE id = :id)")
                                .param("id", id)
                                .query(Boolean.class)
                                .single());
    }

    /** Removes the user record, consents and audit entries. Works only after startDeletion. */
    public void erase(UUID id) {
        transactions.run(id, () -> jdbc.sql("SELECT erase_current_user()").query().listOfRows());
    }
}
