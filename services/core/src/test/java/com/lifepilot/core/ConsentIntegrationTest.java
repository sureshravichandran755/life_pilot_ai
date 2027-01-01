package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lifepilot.core.system.ProblemException;
import com.lifepilot.core.userdata.UserTransactions;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Criterion 7 of the M1 spec. */
class ConsentIntegrationTest extends CoreIntegrationTest {

    @Autowired UserTransactions transactions;

    private static final String GRANT = "{\"granted\": true, \"noticeVersion\": \"diary-1\"}";
    private static final String WITHDRAW = "{\"granted\": false}";

    @Test
    void noticesArePublic() throws Exception {
        var notices = body(get("/api/v1/privacy/notices?language=hi", null));

        assertThat(notices.get("contact").isNull()).isTrue();
        var account = notices.get("notices").get(0);
        assertThat(account.get("version").asString()).isEqualTo("account-1");
        // No Hindi translation yet, so English is returned and labelled as English.
        assertThat(account.get("language").asString()).isEqualTo("en");
        assertThat(account.get("text").asString()).contains("18 or over");
    }

    @Test
    void registrationRecordsConsentForTheAccountOnly() throws Exception {
        var consents = body(get("/api/v1/me/consents", newUser().token()));

        var current = consents.get("current");
        assertThat(current.get(0).get("purpose").asString()).isEqualTo("account");
        assertThat(current.get(0).get("granted").asBoolean()).isTrue();
        assertThat(current.get(1).get("purpose").asString()).isEqualTo("diary");
        assertThat(current.get(1).get("granted").asBoolean()).isFalse();
        assertThat(current.get(1).get("decidedAt").isNull()).isTrue();
        assertThat(consents.get("history")).hasSize(1);
    }

    @Test
    void processingNeedsConsentAndStopsAfterWithdrawal() throws Exception {
        var user = newUser();
        assertConsentRequired(() -> diary.write(user.id(), "refused"));

        assertThat(put("/api/v1/me/consents/diary", user.token(), GRANT).statusCode())
                .isEqualTo(200);
        diary.write(user.id(), "allowed");

        var withdrawn = body(put("/api/v1/me/consents/diary", user.token(), WITHDRAW));
        assertThat(withdrawn.get("granted").asBoolean()).isFalse();
        assertConsentRequired(() -> diary.write(user.id(), "refused again"));

        // The data is erased in the background. The locked copy gets it, as the settings say.
        eventually(() -> diary.export(user.id()).isEmpty());
        var copies =
                owner().sql("SELECT content::text FROM retained_records WHERE user_id = :id")
                        .param("id", user.id())
                        .query(String.class)
                        .list();
        assertThat(copies).containsExactly("[\"allowed\"]");
        assertThat(get("/api/v1/me/activity", user.token()).body())
                .contains("consent.granted", "consent.withdrawn", "consent.required", "refused");
        assertThat(body(get("/api/v1/me/consents", user.token())).get("history")).hasSize(3);
    }

    @Test
    void aChangedPurposeNeedsNewConsent() throws Exception {
        var user = newUser();
        addNotice("travel", 1, true);
        put(
                "/api/v1/me/consents/travel",
                user.token(),
                "{\"granted\": true, \"noticeVersion\": \"travel-1\"}");

        addNotice("travel", 2, false);
        assertThat(travel(user).get("newConsentNeeded").asBoolean()).isFalse();

        addNotice("travel", 3, true);
        assertThat(travel(user).get("newConsentNeeded").asBoolean()).isTrue();
        assertProblem(
                put(
                        "/api/v1/me/consents/travel",
                        user.token(),
                        "{\"granted\": true, \"noticeVersion\": \"travel-2\"}"),
                409,
                "notice-outdated");
    }

    @Test
    void theAccountPurposePointsToDeletion() throws Exception {
        var user = newUser();
        assertProblem(
                put("/api/v1/me/consents/account", user.token(), WITHDRAW),
                409,
                "account-deletion-required");
    }

    @Test
    void invalidDecisionsAreRefused() throws Exception {
        var user = newUser();
        assertThat(put("/api/v1/me/consents/unknown", user.token(), GRANT).statusCode())
                .isEqualTo(404);
        assertThat(put("/api/v1/me/consents/diary", user.token(), "{}").statusCode())
                .isEqualTo(400);
        assertThat(put("/api/v1/me/consents/diary", user.token(), "not json").statusCode())
                .isEqualTo(400);
        // Withdrawing twice, or without consent, changes nothing.
        assertThat(put("/api/v1/me/consents/diary", user.token(), WITHDRAW).statusCode())
                .isEqualTo(200);
        assertThat(body(get("/api/v1/me/consents", user.token())).get("history")).hasSize(1);
    }

    private tools.jackson.databind.JsonNode travel(TestUser user) throws Exception {
        for (var state : body(get("/api/v1/me/consents", user.token())).get("current")) {
            if (state.get("purpose").asString().equals("travel")) {
                return state;
            }
        }
        throw new AssertionError("no travel purpose");
    }

    private void addNotice(String purpose, int number, boolean needsNewConsent) {
        owner().sql(
                        """
                        INSERT INTO notices
                            (purpose, number, language, title, body, sha256, needs_new_consent)
                        VALUES (:purpose, :number, 'en', 'Test', 'Test', 'x', :needed)
                        """)
                .param("purpose", purpose)
                .param("number", number)
                .param("needed", needsNewConsent)
                .update();
    }

    /** Otherwise the erasure could take data that the user saved under the new consent. */
    @Test
    void consentCanBeGivenAgainOnlyAfterTheOldDataIsErased() throws Exception {
        var user = newUser();
        put("/api/v1/me/consents/diary", user.token(), GRANT);
        diary.write(user.id(), "old");

        // An erasure that cannot run yet, as after an outage.
        owner().sql(
                        """
                        INSERT INTO jobs (type, user_id, payload, run_after)
                        VALUES ('purpose-erasure', :id, '{"purpose": "diary"}',
                                now() + interval '1 hour')
                        """)
                .param("id", user.id())
                .update();
        assertProblem(
                put("/api/v1/me/consents/diary", user.token(), GRANT),
                503,
                "temporarily-unavailable");

        owner().sql("UPDATE jobs SET run_after = now() WHERE user_id = :id")
                .param("id", user.id())
                .update();
        eventually(() -> diary.export(user.id()).isEmpty());
        eventually(() -> grantStatus(user) == 200);
        diary.write(user.id(), "new");
        assertThat(diary.export(user.id())).containsExactly("new");
    }

    @Test
    void aWithdrawalWaitsForAWriteInProgress() throws Exception {
        var user = newUser();
        put("/api/v1/me/consents/diary", user.token(), GRANT);

        try (var threads = Executors.newSingleThreadExecutor()) {
            var withdrawal =
                    transactions.call(
                            user.id(),
                            () -> {
                                diary.write(user.id(), "in progress");
                                var request =
                                        threads.submit(() ->
                                                put(
                                                        "/api/v1/me/consents/diary",
                                                        user.token(),
                                                        WITHDRAW));
                                assertThatThrownBy(() -> request.get(1, TimeUnit.SECONDS))
                                        .isInstanceOf(TimeoutException.class);
                                return request;
                            });
            assertThat(withdrawal.get().statusCode()).isEqualTo(200);
        }
        eventually(() -> diary.export(user.id()).isEmpty());
    }

    private int grantStatus(TestUser user) {
        try {
            return put("/api/v1/me/consents/diary", user.token(), GRANT).statusCode();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertConsentRequired(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        ProblemException.class,
                        e -> {
                            assertThat(e.status().value()).isEqualTo(403);
                            assertThat(e.type()).isEqualTo("consent-required");
                            assertThat(e.properties()).containsEntry("purpose", "diary");
                        });
    }
}
