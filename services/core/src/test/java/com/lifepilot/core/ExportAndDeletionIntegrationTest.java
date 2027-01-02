package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Criteria 9 to 14 and 16 of the M1 spec. */
@ExtendWith(OutputCaptureExtension.class)
class ExportAndDeletionIntegrationTest extends CoreIntegrationTest {

    private static final String CONFIRMED = "{\"confirmed\": true}";

    @Test
    void theExportHasEverythingAboutTheUser() throws Exception {
        var user = newUser();
        put(
                "/api/v1/me/consents/diary",
                user.token(),
                "{\"granted\": true, \"noticeVersion\": \"diary-1\"}");
        diary.write(user.id(), "my entry");

        var response = post("/api/v1/me/export", user.token(), "");

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(response.headers().firstValue("Content-Disposition").orElse(""))
                .contains("lifepilot-data.json");
        var data = body(response).get("data");
        assertThat(data.propertyNames())
                .containsExactlyInAnyOrder(
                        "account", "activity", "consents", "diary", "profile", "sign-in-history");
        assertThat(data.get("account").get("id").asString()).isEqualTo(user.id().toString());
        assertThat(data.get("account").get("email").asString()).isEqualTo(user.account().email());
        assertThat(data.get("account").has("adultConfirmedAt")).isTrue();
        assertThat(data.get("consents")).hasSize(2);
        assertThat(data.get("diary").get(0).asString()).isEqualTo("my entry");
        assertThat(data.get("sign-in-history").get(0).get("ipAddress").asString())
                .isEqualTo("192.0.2.1");
        assertThat(data.get("activity").toString())
                .contains("account.registered", "consent.granted", "data.exported");
        assertThat(body(response).get("sharedWith")).isEmpty();
    }

    @Test
    void exportsAreLimitedAndNeverIncomplete() throws Exception {
        var user = newUser();
        keycloak.setAdminDown(true);
        assertProblem(post("/api/v1/me/export", user.token(), ""), 503, "temporarily-unavailable");
        keycloak.setAdminDown(false);

        for (int i = 0; i < 5; i++) {
            assertThat(post("/api/v1/me/export", user.token(), "").statusCode()).isEqualTo(200);
        }
        assertProblem(post("/api/v1/me/export", user.token(), ""), 429, "too-many-requests");
    }

    @Test
    void sensitiveActionsNeedARecentSignIn() throws Exception {
        var user = newUser();
        long old = Instant.now().minus(Duration.ofMinutes(11)).getEpochSecond();
        var tokens =
                List.of(
                        keycloak.token(user.account(), c -> c.claim("auth_time", old)),
                        keycloak.token(user.account(), c -> c.claim("auth_time", null)));

        for (String token : tokens) {
            for (String path : List.of("/api/v1/me/export", "/api/v1/me/deletion")) {
                var response = post(path, token, CONFIRMED);
                assertProblem(response, 401, "recent-sign-in-required");
                assertThat(response.headers().firstValue("WWW-Authenticate").orElse(""))
                        .contains("insufficient_user_authentication", "max_age=\"600\"");
            }
            assertThat(get("/api/v1/me", token).statusCode()).isEqualTo(200);
        }
        assertThat(get("/api/v1/me/activity", user.token()).body())
                .contains("recent-sign-in-required");
    }

    @Test
    void deletionErasesEverythingExceptTheLockedCopy() throws Exception {
        var user = newUser();
        put(
                "/api/v1/me/consents/diary",
                user.token(),
                "{\"granted\": true, \"noticeVersion\": \"diary-1\"}");
        diary.write(user.id(), "my entry");
        assertThat(post("/api/v1/me/deletion", user.token(), "{}").statusCode()).isEqualTo(400);
        var preview = body(get("/api/v1/me/deletion", user.token()));
        assertThat(get("/api/v1/me", user.token()).statusCode()).isEqualTo(200);

        var response = post("/api/v1/me/deletion", user.token(), CONFIRMED);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
        var deletion = body(response);
        assertThat(deletion.get("erased").toString())
                .isEqualTo("[\"account\",\"activity\",\"consents\",\"diary\",\"profile\"]");
        assertThat(deletion.get("kept").toString())
                .isEqualTo(
                        "[\"account\",\"activity\",\"consents\",\"diary\",\"profile\","
                                + "\"sign-in-history\"]");
        assertThat(preview.get("erased")).isEqualTo(deletion.get("erased"));
        assertThat(preview.get("kept")).isEqualTo(deletion.get("kept"));
        var keptUntil = Instant.parse(deletion.get("keptUntil").asString());
        assertThat(Duration.between(Instant.now(), keptUntil).toDays()).isBetween(363L, 366L);

        // The token is still valid for minutes, but the account is locked already.
        assertRefusedEverywhere(user);

        eventually(() -> !keycloak.exists(user.account()) && jobs(user) == 0);
        for (String sql :
                List.of(
                        "SELECT count(*) FROM users WHERE id = :id",
                        "SELECT count(*) FROM consent_events WHERE user_id = :id",
                        "SELECT count(*) FROM audit_events WHERE user_id = :id",
                        "SELECT count(*) FROM diary_entries WHERE user_id = :id")) {
            assertThat(count(sql, user)).as(sql).isZero();
        }
        var copies =
                owner().sql(
                                "SELECT data_type, content::text AS content, erase_after"
                                        + " FROM retained_records WHERE user_id = :id"
                                        + " ORDER BY data_type")
                        .param("id", user.id())
                        .query()
                        .listOfRows();
        assertThat(copies)
                .extracting(copy -> copy.get("data_type"))
                .containsExactly("account", "activity", "consents", "diary");
        assertThat(copies.get(0).get("content").toString()).contains(user.account().email());
        assertThat(copies.get(1).get("content").toString())
                .contains("deletion.requested", "account.erased");
        assertThat(
                        owner().sql(
                                        "SELECT DISTINCT erase_after FROM retained_records"
                                                + " WHERE user_id = :id")
                                .param("id", user.id())
                                .query(OffsetDateTime.class)
                                .single()
                                .toInstant())
                .isCloseTo(
                        keptUntil,
                        org.assertj.core.api.Assertions.within(
                                1, java.time.temporal.ChronoUnit.MILLIS));

        // A leftover token cannot bring the account back.
        assertProblem(
                post(
                        "/api/v1/registration",
                        user.token(),
                        "{\"adultConfirmed\": true, \"noticeVersion\": \"account-1\","
                                + " \"language\": \"en\"}"),
                401,
                "unauthenticated");
    }

    @Test
    void deletionFinishesAfterKeycloakWasDown() throws Exception {
        var user = newUser();
        keycloak.setAdminDown(true);

        assertThat(post("/api/v1/me/deletion", user.token(), CONFIRMED).statusCode())
                .isEqualTo(202);

        eventually(() -> attempts(user) >= 2);
        assertRefusedEverywhere(user);
        assertThat(keycloak.exists(user.account())).isTrue();

        keycloak.setAdminDown(false);
        eventually(() -> !keycloak.exists(user.account()) && jobs(user) == 0);
        assertThat(count("SELECT count(*) FROM users WHERE id = :id", user)).isZero();
        // The retries did not create the locked copy twice.
        assertThat(count("SELECT count(*) FROM retained_records WHERE user_id = :id", user))
                .isEqualTo(4);
    }

    @Test
    void onlyExpiredRecordsAreErased() throws Exception {
        var user = newUser();
        owner().sql(
                        """
                        INSERT INTO retained_records (user_id, data_type, content, erase_after)
                        VALUES (:id, 'expired', '{}', now() - interval '1 second'),
                               (:id, 'current', '{}', now() + interval '1 day')
                        """)
                .param("id", user.id())
                .update();
        owner().sql(
                        """
                        INSERT INTO audit_events (user_id, actor, action, result, at)
                        VALUES (:id, 'user', 'over-a-year', 'done', now() - interval '366 days'),
                               (:id, 'user', 'under-a-year', 'done', now() - interval '364 days')
                        """)
                .param("id", user.id())
                .update();

        jdbc.sql("SELECT * FROM erase_expired_records()").query().singleRow();

        assertThat(
                        owner().sql("SELECT data_type FROM retained_records WHERE user_id = :id")
                                .param("id", user.id())
                                .query(String.class)
                                .list())
                .containsExactly("current");
        assertThat(get("/api/v1/me/activity", user.token()).body())
                .contains("under-a-year", "account.registered")
                .doesNotContain("over-a-year");
    }

    @Test
    void activityIsReturnedInPages() throws Exception {
        var user = newUser();
        var first = body(get("/api/v1/me/activity?limit=1", user.token()));
        var second =
                body(
                        get(
                                "/api/v1/me/activity?limit=1&before=" + first.get("next").asLong(),
                                user.token()));

        assertThat(first.get("entries").get(0).get("action").asString())
                .isEqualTo("consent.granted");
        assertThat(second.get("entries").get(0).get("action").asString())
                .isEqualTo("account.registered");
        assertThat(second.get("entries").get(0).get("traceId").isNull()).isFalse();
        assertThat(get("/api/v1/me/activity?limit=1000", user.token()).statusCode()).isEqualTo(400);
    }

    @Test
    void personalDataStaysOutOfTheLogs(CapturedOutput output) throws Exception {
        var user = newUser();
        post("/api/v1/me/export", user.token(), "");
        get("/api/v1/me", keycloak.forgedToken(user.account()));
        keycloak.setAdminDown(true);
        post("/api/v1/me/deletion", user.token(), CONFIRMED);
        eventually(() -> attempts(user) >= 1);
        keycloak.setAdminDown(false);
        eventually(() -> jobs(user) == 0);

        assertThat(output.getAll())
                .contains("request completed", "account-deletion")
                .doesNotContain(
                        "canary",
                        user.token(),
                        user.token().split("\\.")[2],
                        user.id().toString(),
                        user.account().id());
    }

    private void assertRefusedEverywhere(TestUser user) throws Exception {
        for (String path : List.of("/api/v1/me", "/api/v1/me/consents", "/api/v1/me/activity")) {
            assertProblem(get(path, user.token()), 401, "unauthenticated");
        }
        assertProblem(post("/api/v1/me/export", user.token(), ""), 401, "unauthenticated");
        assertProblem(post("/api/v1/me/deletion", user.token(), CONFIRMED), 401, "unauthenticated");
    }

    private long jobs(TestUser user) {
        return count("SELECT count(*) FROM jobs WHERE user_id = :id", user);
    }

    private long attempts(TestUser user) {
        return count("SELECT coalesce(max(attempts), 0) FROM jobs WHERE user_id = :id", user);
    }

    private long count(String sql, TestUser user) {
        return owner().sql(sql).param("id", user.id()).query(Long.class).single();
    }
}
