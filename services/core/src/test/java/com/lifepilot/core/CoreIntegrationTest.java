package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs core with a real PostgreSQL. All subclasses share one running application, so each test
 * creates its own users.
 */
@Tag("integration")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.flyway.locations=classpath:db/migration,classpath:db/testdata",
            "lifepilot.retention.rules.diary=copy",
            "lifepilot.jobs.poll-interval=200ms",
            "lifepilot.jobs.first-retry=200ms",
            "lifepilot.ai.base-url=http://127.0.0.1:1"
        })
@Import({PostgresConfiguration.class, Diary.class})
public abstract class CoreIntegrationTest {

    protected static final FakeKeycloak keycloak = FakeKeycloak.INSTANCE;

    protected record TestUser(FakeKeycloak.Account account, String token, UUID id) {}

    private static final JsonMapper json = new JsonMapper();
    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort int port;

    /** Runs as lifepilot_app, like core itself. */
    @Autowired protected JdbcClient jdbc;

    @Autowired PostgreSQLContainer postgres;
    @Autowired protected Diary diary;

    @DynamicPropertySource
    static void keycloakUrl(DynamicPropertyRegistry registry) {
        registry.add("lifepilot.keycloak.url", keycloak::url);
        registry.add("lifepilot.keycloak.issuer", keycloak::issuer);
        registry.add("lifepilot.keycloak.client-secret", () -> "canary-client-secret");
    }

    @AfterEach
    void startKeycloakAgain() {
        keycloak.setAdminDown(false);
    }

    protected TestUser newUser() throws Exception {
        var account = keycloak.newAccount();
        var token = keycloak.token(account);
        var response =
                post(
                        "/api/v1/registration",
                        token,
                        """
                        {"adultConfirmed": true, "noticeVersion": "account-1", "language": "en"}
                        """);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return new TestUser(account, token, UUID.fromString(body(response).get("id").asString()));
    }

    /** Connects as the database owner, who can see everything. */
    protected JdbcClient owner() {
        return JdbcClient.create(
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                        PostgresConfiguration.url(postgres),
                        "lifepilot_owner",
                        PostgresConfiguration.OWNER_PASSWORD));
    }

    protected HttpResponse<String> get(String path, String token) throws Exception {
        return send("GET", path, token, null);
    }

    protected HttpResponse<String> post(String path, String token, String body) throws Exception {
        return send("POST", path, token, body);
    }

    protected HttpResponse<String> put(String path, String token, String body) throws Exception {
        return send("PUT", path, token, body);
    }

    private HttpResponse<String> send(String method, String path, String token, String body)
            throws Exception {
        var request =
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                        .method(
                                method,
                                body == null
                                        ? HttpRequest.BodyPublishers.noBody()
                                        : HttpRequest.BodyPublishers.ofString(body))
                        .header("Content-Type", "application/json");
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected static JsonNode body(HttpResponse<String> response) {
        return json.readTree(response.body());
    }

    protected static void assertProblem(HttpResponse<String> response, int status, String type) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .startsWith("application/problem+json");
        assertThat(body(response).get("type").asString())
                .isEqualTo("urn:lifepilot:problem:" + type);
    }

    protected static void eventually(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("timed out").isLessThan(deadline);
            Thread.sleep(50);
        }
    }
}
