package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lifepilot.core.userdata.UserTransactions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** The backend part of criteria 7 to 13 of the M2 spec. */
@ExtendWith(OutputCaptureExtension.class)
class ProfileIntegrationTest extends CoreIntegrationTest {

    private static final String PROFILE = "/api/v1/me/profile";
    private static final String CONSENT = "/api/v1/me/consents/profile";
    private static final String GRANT = "{\"granted\": true, \"noticeVersion\": \"profile-1\"}";
    private static final String PLAYER =
            """
            {"name":"Asha","mode":"player","sports":[\
            {"code":"badminton","otherName":null,"level":"amateur"},\
            {"code":"other","otherName":"Mallakhamb","level":"recreational"}]}\
            """;

    @Autowired UserTransactions transactions;

    @Test
    void nothingIsStoredWithoutConsent() throws Exception {
        var user = newUser();

        assertProblem(get(PROFILE, user.token()), 403, "consent-required");
        var refused = put(PROFILE, user.token(), PLAYER);

        assertProblem(refused, 403, "consent-required");
        assertThat(body(refused).get("purpose").asString()).isEqualTo("profile");
        assertThat(stored(user)).isZero();
    }

    @Test
    void oneAccountSwitchesModesAndKeepsItsSports() throws Exception {
        var user = userWithConsent();
        assertThat(get(PROFILE, user.token()).body())
                .isEqualTo("{\"name\":null,\"mode\":\"normal\",\"sports\":[]}");

        assertThat(put(PROFILE, user.token(), PLAYER).body()).isEqualTo(PLAYER);
        assertThat(get(PROFILE, user.token()).body()).isEqualTo(PLAYER);

        var normal = PLAYER.replace("player", "normal");
        assertThat(put(PROFILE, user.token(), normal).statusCode()).isEqualTo(200);
        assertThat(get(PROFILE, user.token()).body()).isEqualTo(normal);

        var activity = get("/api/v1/me/activity", user.token()).body();
        assertThat(activity).contains("profile.saved").doesNotContain("Asha", "badminton");
    }

    @Test
    void playerNeedsASport() throws Exception {
        var user = userWithConsent();
        assertProblem(
                put(PROFILE, user.token(), "{\"name\":null,\"mode\":\"player\",\"sports\":[]}"),
                400,
                "sport-required");
        assertThat(stored(user)).isZero();
    }

    @Test
    void invalidProfilesAreRefused() throws Exception {
        var user = userWithConsent();
        String badminton = sport("badminton", null, "amateur");
        for (String request :
                List.of(
                        "{}",
                        profile("null", "coach", badminton),
                        profile("\"  \"", "normal", ""),
                        profile("\"" + "a".repeat(51) + "\"", "normal", ""),
                        profile("\"a\\u0000b\"", "normal", ""),
                        profile("null", "player", "null"),
                        profile("null", "player", sport("quidditch", null, "amateur")),
                        profile("null", "player", sport("badminton", null, "olympic")),
                        profile("null", "player", sport("badminton", "My name", "amateur")),
                        profile("null", "player", sport("other", null, "amateur")),
                        profile("null", "player", sport("other", "a".repeat(41), "amateur")),
                        profile("null", "player", badminton + "," + badminton),
                        profile(
                                "null",
                                "player",
                                String.join(",", java.util.Collections.nCopies(6, other()))))) {
            assertThat(put(PROFILE, user.token(), request).statusCode()).as(request).isEqualTo(400);
        }
        assertThat(stored(user)).isZero();
    }

    @Test
    void namesInAnyScriptAreCountedInCharacters() throws Exception {
        var user = userWithConsent();
        var name = "\uD83C\uDFF8".repeat(50);
        var saved = put(PROFILE, user.token(), profile("\" " + name + " \"", "normal", ""));
        assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
        assertThat(body(get(PROFILE, user.token())).get("name").asString()).isEqualTo(name);
    }

    @Test
    void usersCannotReachEachOthersProfile() throws Exception {
        var asha = userWithConsent();
        var ravi = userWithConsent();
        put(PROFILE, asha.token(), PLAYER);

        assertThat(get(PROFILE, ravi.token()).body()).doesNotContain("Asha");
        transactions.run(
                ravi.id(),
                () -> {
                    for (String table : List.of("profiles", "profile_sports")) {
                        assertThat(
                                        jdbc.sql("SELECT count(*) FROM " + table)
                                                .query(Long.class)
                                                .single())
                                .isZero();
                        assertThat(jdbc.sql("DELETE FROM " + table).update()).isZero();
                    }
                    assertThat(jdbc.sql("UPDATE profiles SET name = 'x'").update()).isZero();
                });
        assertThatThrownBy(() ->
                        transactions.run(
                                ravi.id(),
                                () ->
                                        jdbc.sql(
                                                        "INSERT INTO profiles (user_id, mode)"
                                                                + " VALUES (:id, 'normal')")
                                                .param("id", asha.id())
                                                .update()))
                .hasStackTraceContaining("row-level security");
        assertThat(get(PROFILE, asha.token()).body()).isEqualTo(PLAYER);
    }

    @Test
    void withdrawingConsentErasesTheProfile() throws Exception {
        var user = userWithConsent();
        put(PROFILE, user.token(), PLAYER);

        put(CONSENT, user.token(), "{\"granted\": false}");

        assertProblem(get(PROFILE, user.token()), 403, "consent-required");
        eventually(() -> stored(user) == 0);
        // Agreeing again starts from an empty profile.
        eventually(() -> grantStatus(user) == 200);
        assertThat(body(get(PROFILE, user.token())).get("mode").asString()).isEqualTo("normal");
    }

    @Test
    void theExportHasTheProfile() throws Exception {
        var user = userWithConsent();
        put(PROFILE, user.token(), PLAYER);
        var data = body(post("/api/v1/me/export", user.token(), "")).get("data");
        assertThat(data.get("profile").toString()).isEqualTo(PLAYER);
    }

    @Test
    void sportsAreListedWithOtherLast() throws Exception {
        assertProblem(get("/api/v1/sports", null), 401, "unauthenticated");
        var sports = body(get("/api/v1/sports", newUser().token())).get("sports");
        assertThat(sports).hasSize(33);
        assertThat(sports.get(0).toString())
                .isEqualTo("{\"code\":\"archery\",\"name\":\"Archery\"}");
        assertThat(sports.get(32).get("code").asString()).isEqualTo("other");
    }

    @Test
    void profilesStayOutOfTheLogs(CapturedOutput output) throws Exception {
        var user = userWithConsent();
        put(PROFILE, user.token(), PLAYER.replace("Asha", "canary-name"));
        put(PROFILE, user.token(), PLAYER.replace("amateur", "canary-level"));
        put(PROFILE, user.token(), PLAYER.replace("badminton", "canary-sport"));
        assertThat(output.getAll()).contains("request completed").doesNotContain("canary-");
    }

    private TestUser userWithConsent() throws Exception {
        var user = newUser();
        assertThat(grantStatus(user)).isEqualTo(200);
        return user;
    }

    private int grantStatus(TestUser user) {
        try {
            return put(CONSENT, user.token(), GRANT).statusCode();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private long stored(TestUser user) {
        return owner().sql(
                        "SELECT (SELECT count(*) FROM profiles WHERE user_id = :id)"
                                + " + (SELECT count(*) FROM profile_sports WHERE user_id = :id)")
                .param("id", user.id())
                .query(Long.class)
                .single();
    }

    private static String profile(String name, String mode, String sports) {
        return "{\"name\":%s,\"mode\":\"%s\",\"sports\":[%s]}".formatted(name, mode, sports);
    }

    private static String sport(String code, String otherName, String level) {
        return "{\"code\":\"%s\",\"otherName\":%s,\"level\":\"%s\"}"
                .formatted(code, otherName == null ? null : "\"" + otherName + "\"", level);
    }

    private static String other() {
        return sport("other", "Mallakhamb", "amateur");
    }
}
