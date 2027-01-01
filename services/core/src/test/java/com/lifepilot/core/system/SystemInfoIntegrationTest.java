package com.lifepilot.core.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.lifepilot.core.FakeKeycloak;
import com.lifepilot.core.PostgresConfiguration;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class SystemInfoIntegrationTest {

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACEPARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";

    private static final List<String> receivedTraceparents = new CopyOnWriteArrayList<>();
    private static final HttpServer aiService = startAiService();
    private static volatile int aiStatus = 200;

    private static final FakeKeycloak keycloak = FakeKeycloak.INSTANCE;

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort int port;

    @DynamicPropertySource
    static void aiUrl(DynamicPropertyRegistry registry) {
        registry.add(
                "lifepilot.ai.base-url",
                () -> "http://127.0.0.1:" + aiService.getAddress().getPort());
        registry.add("lifepilot.keycloak.url", keycloak::url);
        registry.add("lifepilot.keycloak.issuer", keycloak::issuer);
        registry.add("lifepilot.keycloak.client-secret", () -> "secret");
    }

    @BeforeEach
    void reset() {
        aiStatus = 200;
        receivedTraceparents.clear();
    }

    @AfterAll
    static void stopAiService() {
        aiService.stop(0);
    }

    @Test
    void reportsEveryComponentAsUp() throws Exception {
        var response = get("/api/v1/system/info");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .isEqualTo(
                        "{\"service\":\"core\",\"version\":\"0.1.0\","
                                + "\"components\":{\"database\":\"up\",\"ai\":\"up\"}}");
    }

    @Test
    void staysReadyWhenTheAiServiceIsDown() throws Exception {
        aiStatus = 503;

        assertThat(get("/api/v1/system/info").body()).contains("\"ai\":\"down\"");
        assertThat(get("/health/ready").statusCode()).isEqualTo(200);
    }

    @Test
    void passesTheTraceIdToTheAiServiceAndTheLogs(CapturedOutput output) throws Exception {
        get("/api/v1/system/info", "traceparent", TRACEPARENT);

        assertThat(receivedTraceparents)
                .singleElement()
                .asString()
                .startsWith("00-" + TRACE_ID + "-");
        assertThat(output.getOut().lines().filter(line -> line.contains("request completed")))
                .singleElement()
                .asString()
                .contains(TRACE_ID);
    }

    @Test
    void neverLogsHeadersQueryStringsBodiesOrUnknownPaths(CapturedOutput output) throws Exception {
        var request =
                HttpRequest.newBuilder(uri("/api/v1/canary-path?token=canary-query"))
                        .header("Authorization", "Bearer canary-header")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"note\":\"canary-body\"}"))
                        .header("Content-Type", "application/json")
                        .build();
        http.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(output.getAll()).contains("request completed").doesNotContain("canary");
    }

    @Test
    void returnsErrorsAsProblemDetails() throws Exception {
        var response = get("/api/v1/does-not-exist", "Authorization", bearer());

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(
                        type -> assertThat(type).startsWith("application/problem+json"));
    }

    @Test
    void exposesOnlyHealthFromTheManagementEndpoints() throws Exception {
        assertThat(get("/health/live").body()).contains("\"status\":\"UP\"");
        for (String path : List.of("/env", "/beans", "/metrics", "/modulith", "/heapdump")) {
            assertThat(get(path, "Authorization", bearer()).statusCode()).as(path).isEqualTo(404);
        }
    }

    @Test
    void publishesTheKeysThatVerifyItsTokens() throws Exception {
        assertThat(get("/api/v1/system/service-keys").body())
                .contains("\"kty\":\"EC\"")
                .doesNotContain("\"d\"");
    }

    private static String bearer() {
        return "Bearer " + keycloak.token(keycloak.newAccount());
    }

    private HttpResponse<String> get(String path, String... headers) throws Exception {
        var request = HttpRequest.newBuilder(uri(path));
        if (headers.length > 0) {
            request.headers(headers);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static HttpServer startAiService() {
        try {
            var server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext(
                    "/v1/system/info",
                    exchange -> {
                        receivedTraceparents.add(
                                exchange.getRequestHeaders().getFirst("traceparent"));
                        exchange.sendResponseHeaders(aiStatus, -1);
                        exchange.close();
                    });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
