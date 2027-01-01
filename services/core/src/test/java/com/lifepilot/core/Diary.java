package com.lifepilot.core;

import com.lifepilot.core.consent.ConsentGuard;
import com.lifepilot.core.userdata.PersonalData;
import com.lifepilot.core.userdata.UserTransactions;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Stands in for a later module that needs consent for its data. */
@TestComponent
public class Diary implements PersonalData {

    private final JdbcClient jdbc;
    private final UserTransactions transactions;
    private final ConsentGuard consent;

    Diary(JdbcClient jdbc, UserTransactions transactions, ConsentGuard consent) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.consent = consent;
    }

    public void write(UUID userId, String text) {
        transactions.run(
                userId,
                () -> {
                    consent.require(userId, "diary");
                    jdbc.sql("INSERT INTO diary_entries (user_id, text) VALUES (:user, :text)")
                            .param("user", userId)
                            .param("text", text)
                            .update();
                });
    }

    @Override
    public String name() {
        return "diary";
    }

    @Override
    public String purpose() {
        return "diary";
    }

    @Override
    public Set<String> tables() {
        return Set.of("diary_entries");
    }

    @Override
    public List<String> export(UUID userId) {
        return transactions.call(
                userId,
                () ->
                        jdbc.sql("SELECT text FROM diary_entries ORDER BY id")
                                .query(String.class)
                                .list());
    }

    @Override
    public void erase(UUID userId) {
        jdbc.sql("DELETE FROM diary_entries WHERE user_id = :user").param("user", userId).update();
    }
}
