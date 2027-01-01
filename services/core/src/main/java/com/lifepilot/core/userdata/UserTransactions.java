package com.lifepilot.core.userdata;

import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The only way to reach user data. Tells PostgreSQL which user the transaction is for, and
 * row-level security then hides everyone else's rows. The setting ends with the transaction, so it
 * never stays on a pooled connection.
 */
@Component
public class UserTransactions {

    private final JdbcClient jdbc;
    private final TransactionTemplate joining;
    private final TransactionTemplate separate;

    UserTransactions(JdbcClient jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.joining = new TransactionTemplate(transactions);
        this.separate = new TransactionTemplate(transactions);
        this.separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Joins the current transaction if there is one. It must be for the same user. */
    public <T> T call(UUID userId, Supplier<T> work) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            requireSameUser(userId);
        }
        return execute(joining, userId, work);
    }

    public void run(UUID userId, Runnable work) {
        call(
                userId,
                () -> {
                    work.run();
                    return null;
                });
    }

    /** For records that must survive when the current transaction fails. */
    public void runSeparately(UUID userId, Runnable work) {
        execute(
                separate,
                userId,
                () -> {
                    work.run();
                    return null;
                });
    }

    private <T> T execute(TransactionTemplate template, UUID userId, Supplier<T> work) {
        return template.execute(status -> {
            jdbc.sql("SELECT set_config('app.user_id', :id, true)")
                    .param("id", userId.toString())
                    .query(String.class)
                    .single();
            return work.get();
        });
    }

    private void requireSameUser(UUID userId) {
        var current =
                jdbc.sql("SELECT coalesce(current_setting('app.user_id', true), '')")
                        .query(String.class)
                        .single();
        if (!current.isEmpty() && !current.equals(userId.toString())) {
            throw new IllegalStateException("a transaction cannot switch to another user");
        }
    }
}
