package com.lifepilot.core;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Issues access tokens and answers the few admin calls that core makes. The full-stack test uses
 * the real Keycloak.
 */
public final class FakeKeycloak {

    public static final FakeKeycloak INSTANCE = new FakeKeycloak();

    private static final String ADMIN = "/admin/realms/lifepilot";

    public record Account(String id, String email) {}

    private final JsonMapper json = new JsonMapper();
    private final RSAKey key = newKey();
    private final Map<String, Map<String, Object>> users = new ConcurrentHashMap<>();
    private final HttpServer server;
    private volatile boolean adminDown;
    private volatile String adminToken = UUID.randomUUID().toString();

    private FakeKeycloak() {
        try {
            server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::answer);
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public String issuer() {
        return url() + "/realms/lifepilot";
    }

    public Account newAccount() {
        var id = UUID.randomUUID().toString();
        var email = "user-" + id + "@canary.test";
        users.put(
                id,
                new ConcurrentHashMap<>(
                        Map.of(
                                "id",
                                id,
                                "email",
                                email,
                                "enabled",
                                true,
                                "emailVerified",
                                true,
                                "createdTimestamp",
                                1_767_225_600_000L)));
        return new Account(id, email);
    }

    public boolean exists(Account account) {
        return users.containsKey(account.id());
    }

    public boolean isEnabled(Account account) {
        return Boolean.TRUE.equals(users.get(account.id()).get("enabled"));
    }

    public void setAdminDown(boolean down) {
        adminDown = down;
    }

    /** Core's current token stops working, as after a key change. */
    public void revokeAdminToken() {
        adminToken = UUID.randomUUID().toString();
    }

    public String token(Account account) {
        return token(account, claims -> {});
    }

    public String token(Account account, Consumer<JWTClaimsSet.Builder> change) {
        return sign(key, account, change);
    }

    /** Correct in every way except that someone else signed it. */
    public String forgedToken(Account account) {
        return sign(new RSAKey.Builder(newKey()).keyID(key.getKeyID()).build(), account, c -> {});
    }

    private String sign(RSAKey signer, Account account, Consumer<JWTClaimsSet.Builder> change) {
        var now = Instant.now();
        var claims =
                new JWTClaimsSet.Builder()
                        .issuer(issuer())
                        .subject(account.id())
                        .audience("lifepilot-api")
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plusSeconds(300)))
                        .claim("auth_time", now.getEpochSecond())
                        .claim("email", account.email())
                        .claim("email_verified", true);
        change.accept(claims);
        var jwt =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signer.getKeyID()).build(),
                        claims.build());
        try {
            jwt.sign(new RSASSASigner(signer));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return jwt.serialize();
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            exchange.getRequestBody().readAllBytes();
            var path = exchange.getRequestURI().getPath();
            var method = exchange.getRequestMethod();
            if (path.endsWith("/protocol/openid-connect/certs")) {
                send(exchange, 200, new JWKSet(key.toPublicJWK()).toJSONObject());
            } else if (adminDown) {
                send(exchange, 503, Map.of());
            } else if (path.endsWith("/protocol/openid-connect/token")) {
                send(exchange, 200, Map.of("access_token", adminToken, "expires_in", 300));
            } else if (!("Bearer " + adminToken)
                    .equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                send(exchange, 401, Map.of());
            } else if (path.equals(ADMIN + "/events")) {
                send(
                        exchange,
                        200,
                        List.of(
                                Map.of(
                                        "type",
                                        "LOGIN",
                                        "time",
                                        1_767_225_600_000L,
                                        "ipAddress",
                                        "192.0.2.1")));
            } else {
                var parts = path.substring((ADMIN + "/users/").length()).split("/");
                var user = users.get(parts[0]);
                if (user == null) {
                    send(exchange, 404, Map.of());
                } else if (parts.length == 2 && parts[1].equals("sessions")) {
                    send(exchange, 200, List.of());
                } else if (parts.length == 2 && parts[1].equals("logout")) {
                    send(exchange, 204, null);
                } else if (method.equals("PUT")) {
                    user.put("enabled", false);
                    send(exchange, 204, null);
                } else if (method.equals("DELETE")) {
                    users.remove(parts[0]);
                    send(exchange, 204, null);
                } else {
                    send(exchange, 200, user);
                }
            }
        }
    }

    private void send(HttpExchange exchange, int status, Object body) throws IOException {
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        var bytes = json.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
