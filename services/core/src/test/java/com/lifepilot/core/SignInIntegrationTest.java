package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Criteria 4, 5 and 6 of the M1 spec. */
class SignInIntegrationTest extends CoreIntegrationTest {

    private static final String REGISTRATION =
            "{\"adultConfirmed\": true, \"noticeVersion\": \"account-1\", \"language\": \"en\"}";

    @Test
    void invalidTokensAreRefused() throws Exception {
        var account = newUser().account();
        var past = Date.from(Instant.now().minusSeconds(600));
        var tokens =
                List.of(
                        "not-a-token",
                        keycloak.forgedToken(account),
                        keycloak.token(account, c -> c.expirationTime(past)),
                        keycloak.token(account, c -> c.issuer("https://other.test/realms/x")),
                        keycloak.token(account, c -> c.audience("another-api")),
                        keycloak.token(account, c -> c.audience((String) null)),
                        keycloak.token(account, c -> c.claim("email_verified", false)),
                        keycloak.token(account, c -> c.claim("email_verified", null)),
                        keycloak.token(account, c -> c.subject(null)),
                        unsigned(keycloak.token(account)));

        for (int i = 0; i < tokens.size(); i++) {
            var response = get("/api/v1/me", tokens.get(i));
            assertThat(response.statusCode()).as("token " + i).isEqualTo(401);
            assertProblem(response, 401, "unauthenticated");
        }
        assertThat(get("/api/v1/me", keycloak.token(account)).statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/api/v1/me",
                "/api/v1/me/consents",
                "/api/v1/me/activity",
                "/api/v1/does-not-exist",
                "/env",
                "/error"
            })
    void everythingElseNeedsAToken(String path) throws Exception {
        var response = get(path, null);

        assertProblem(response, 401, "unauthenticated");
        assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
    }

    @Test
    void aNewUserMustRegisterFirst() throws Exception {
        var token = keycloak.token(keycloak.newAccount());

        assertProblem(get("/api/v1/me", token), 403, "registration-required");
        assertProblem(post("/api/v1/me/export", token, ""), 403, "registration-required");
    }

    @Test
    void registrationNeedsAnAdultAndTheCurrentNotice() throws Exception {
        var token = keycloak.token(keycloak.newAccount());

        assertProblem(
                post("/api/v1/registration", token, REGISTRATION.replace("true", "false")),
                400,
                "adult-confirmation-required");
        assertProblem(
                post("/api/v1/registration", token, "{\"noticeVersion\": \"account-1\"}"),
                400,
                "adult-confirmation-required");
        for (String wrong : List.of("account-0", "account-2", "diary-1")) {
            assertProblem(
                    post("/api/v1/registration", token, REGISTRATION.replace("account-1", wrong)),
                    409,
                    "notice-outdated");
        }
        assertProblem(
                post("/api/v1/registration", token, "{\"adultConfirmed\": true}"),
                409,
                "notice-outdated");
        // None of the refused attempts left a record behind.
        assertProblem(get("/api/v1/me", token), 403, "registration-required");
    }

    @Test
    void registrationCanBeRepeated() throws Exception {
        var account = keycloak.newAccount();
        var token = keycloak.token(account);

        List<Integer> statuses;
        try (var threads = Executors.newFixedThreadPool(4)) {
            Callable<Integer> register =
                    () -> post("/api/v1/registration", token, REGISTRATION).statusCode();
            statuses =
                    threads.invokeAll(List.of(register, register, register, register)).stream()
                            .map(result -> result.resultNow())
                            .toList();
        }

        assertThat(statuses).containsOnlyOnce(201).containsOnly(200, 201);
        long records =
                owner().sql("SELECT count(*) FROM users WHERE keycloak_id = :id")
                        .param("id", account.id())
                        .query(Long.class)
                        .single();
        assertThat(records).isOne();
    }

    @Test
    void registrationNeedsAnAccountThatStillExists() throws Exception {
        var unknown = new FakeKeycloak.Account("deleted-account", "x@canary.test");
        assertProblem(
                post("/api/v1/registration", keycloak.token(unknown), REGISTRATION),
                401,
                "unauthenticated");

        keycloak.setAdminDown(true);
        assertProblem(
                post("/api/v1/registration", keycloak.token(keycloak.newAccount()), REGISTRATION),
                503,
                "temporarily-unavailable");
    }

    @Test
    void coreSignsInAgainWhenKeycloakRefusesItsToken() throws Exception {
        newUser();
        keycloak.revokeAdminToken();
        newUser();
    }

    private static String unsigned(String token) {
        var header =
                java.util.Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString("{\"alg\":\"none\"}".getBytes());
        return header + "." + token.split("\\.")[1] + ".";
    }
}
