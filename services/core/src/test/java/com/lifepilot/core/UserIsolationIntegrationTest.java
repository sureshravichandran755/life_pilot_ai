package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lifepilot.core.userdata.PersonalData;
import com.lifepilot.core.userdata.UserTransactions;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

/** Criteria 1, 2, 3 and 8 of the M1 spec. */
class UserIsolationIntegrationTest extends CoreIntegrationTest {

    /** Reviewed tables with a user ID that are not limited to one user. See V2. */
    private static final Set<String> SYSTEM_TABLES = Set.of("jobs", "retained_records");

    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    @Autowired UserTransactions transactions;
    @Autowired List<PersonalData> personalData;

    @Test
    void usersSeeOnlyTheirOwnDataThroughTheApi() throws Exception {
        var anna = newUser();
        var ben = newUser();
        grantDiary(anna);
        diary.write(anna.id(), "canary-anna");

        for (String path : List.of("/api/v1/me", "/api/v1/me/consents", "/api/v1/me/activity")) {
            assertThat(get(path, ben.token()).body())
                    .as(path)
                    .doesNotContain(
                            anna.id().toString(), anna.account().id(), "diary\",\"granted\":true");
        }
        var export = post("/api/v1/me/export", ben.token(), "");
        assertThat(export.statusCode()).isEqualTo(200);
        assertThat(export.body())
                .contains(ben.id().toString(), ben.account().email())
                .doesNotContain(
                        anna.id().toString(),
                        anna.account().id(),
                        anna.account().email(),
                        "canary-anna");

        // Ben's changes do not affect Anna.
        post("/api/v1/me/deletion", ben.token(), "{\"confirmed\": true}");
        eventually(() -> !keycloak.exists(ben.account()));
        assertThat(get("/api/v1/me", anna.token()).statusCode()).isEqualTo(200);
        assertThat(diary.export(anna.id())).containsExactly("canary-anna");
    }

    @Test
    void usersSeeOnlyTheirOwnRowsInSql() throws Exception {
        var anna = newUser();
        var ben = newUser();
        grantDiary(anna);
        diary.write(anna.id(), "private");
        put(
                "/api/v1/me/consents/profile",
                anna.token(),
                "{\"granted\": true, \"noticeVersion\": \"profile-1\"}");
        put(
                "/api/v1/me/profile",
                anna.token(),
                "{\"mode\": \"player\", \"sports\":"
                        + " [{\"code\": \"chess\", \"level\": \"amateur\"}]}");

        for (String table : userTables()) {
            String column = table.equals("users") ? "id" : "user_id";
            String others =
                    "SELECT count(*) FROM " + table + " WHERE " + column + " = '" + anna.id() + "'";
            assertThat(transactions.call(anna.id(), () -> count(others))).as(table).isPositive();
            assertThat(transactions.call(ben.id(), () -> count(others))).as(table).isZero();
            assertThat(count("SELECT count(*) FROM " + table)).as(table + ", no user").isZero();
        }

        int changed =
                transactions.call(
                        ben.id(),
                        () ->
                                jdbc.sql("UPDATE users SET status = 'deleting' WHERE id = :id")
                                                .param("id", anna.id())
                                                .update()
                                        + jdbc.sql("DELETE FROM diary_entries").update());
        assertThat(changed).isZero();
        assertThatThrownBy(() ->
                        transactions.run(
                                ben.id(),
                                () ->
                                        jdbc.sql(
                                                        "INSERT INTO diary_entries"
                                                                + " (user_id, text)"
                                                                + " VALUES (:id, 'x')")
                                                .param("id", anna.id())
                                                .update()))
                .rootCause()
                .hasMessageContaining("row-level security");
    }

    @Test
    void aTransactionCannotSwitchUsers() {
        assertThatThrownBy(() ->
                        transactions.run(
                                UUID.randomUUID(),
                                () -> transactions.run(UUID.randomUUID(), () -> {})))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void everyUserTableIsProtectedAndCoveredByExportAndDeletion() {
        assertThat(unprotectedTables()).isEmpty();
        assertThat(uncoveredTables()).isEmpty();
    }

    @Test
    void aForgottenTableIsDetected() {
        owner().sql("CREATE TABLE forgotten (user_id uuid)").update();
        try {
            assertThat(unprotectedTables()).containsExactly("forgotten");
            assertThat(uncoveredTables()).containsExactly("forgotten");
        } finally {
            owner().sql("DROP TABLE forgotten").update();
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "UPDATE consent_events SET granted = true",
                "DELETE FROM consent_events",
                "TRUNCATE consent_events",
                "UPDATE audit_events SET action = 'x'",
                "DELETE FROM audit_events",
                "TRUNCATE audit_events",
                "UPDATE users SET adult_confirmed_at = now()",
                "DELETE FROM users",
                "SELECT * FROM retained_records",
                "UPDATE retained_records SET erase_after = now()",
                "DELETE FROM retained_records",
                "UPDATE notices SET body = 'x'",
                "ALTER TABLE users DISABLE ROW LEVEL SECURITY",
                "SELECT erase_current_user()"
            })
    void coreCannotRewriteHistory(String sql) throws Exception {
        var user = newUser();
        assertThatThrownBy(() -> transactions.run(user.id(), () -> jdbc.sql(sql).update()))
                .rootCause()
                .isInstanceOfSatisfying(
                        SQLException.class,
                        e -> assertThat(e.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }

    private void grantDiary(TestUser user) throws Exception {
        var response =
                put(
                        "/api/v1/me/consents/diary",
                        user.token(),
                        "{\"granted\": true, \"noticeVersion\": \"diary-1\"}");
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }

    private Set<String> userTables() {
        var tables =
                new TreeSet<>(
                        owner().sql(
                                        """
                                        SELECT c.relname FROM pg_class c
                                        JOIN pg_namespace n ON n.oid = c.relnamespace
                                        WHERE c.relkind IN ('r', 'p') AND n.nspname = 'public'
                                          AND (c.relname = 'users' OR EXISTS (
                                              SELECT 1 FROM pg_attribute a
                                              WHERE a.attrelid = c.oid AND a.attname = 'user_id'
                                                AND NOT a.attisdropped))
                                        """)
                                .query(String.class)
                                .list());
        tables.removeAll(SYSTEM_TABLES);
        return tables;
    }

    private Set<String> unprotectedTables() {
        var tables = userTables();
        tables.removeAll(
                owner().sql(
                                """
                                SELECT c.relname FROM pg_class c
                                WHERE c.relrowsecurity
                                  AND EXISTS (SELECT 1 FROM pg_policy p WHERE p.polrelid = c.oid)
                                """)
                        .query(String.class)
                        .list());
        return tables;
    }

    private Set<String> uncoveredTables() {
        var tables = userTables();
        personalData.forEach(data -> tables.removeAll(data.tables()));
        return tables;
    }
}
