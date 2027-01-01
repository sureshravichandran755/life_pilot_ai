package com.lifepilot.core.identity.internal;

import com.lifepilot.core.identity.SignInAccounts;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Uses Keycloak's admin API as the client lifepilot-core, which may only manage users. */
@Component
class KeycloakAccounts implements SignInAccounts {

    private static final int PAGE = 200;
    private static final ParameterizedTypeReference<Map<String, Object>> OBJECT =
            new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST =
            new ParameterizedTypeReference<>() {};

    private record Token(String value, Instant refreshAt) {}

    private static final Token NONE = new Token("", Instant.MIN);

    private final RestClient client;
    private final RestClient admin;
    private final KeycloakProperties keycloak;
    private volatile Token token = NONE;

    KeycloakAccounts(RestClient.Builder builder, KeycloakProperties keycloak) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(keycloak.connectTimeout());
        requestFactory.setReadTimeout(keycloak.readTimeout());
        this.client =
                builder.baseUrl(keycloak.url().toString()).requestFactory(requestFactory).build();
        this.admin = client.mutate().requestInterceptor(this::signIn).build();
        this.keycloak = keycloak;
    }

    @Override
    public Optional<Map<String, Object>> find(String keycloakId) {
        return user(keycloakId)
                .map(user -> {
                    var details = new LinkedHashMap<String, Object>();
                    details.put("email", user.get("email"));
                    details.put("emailVerified", user.get("emailVerified"));
                    details.put("signUpAt", time(user.get("createdTimestamp")));
                    return details;
                });
    }

    @Override
    public boolean isUsable(String keycloakId) {
        return user(keycloakId)
                .filter(user -> Boolean.TRUE.equals(user.get("enabled")))
                .filter(user -> Boolean.TRUE.equals(user.get("emailVerified")))
                .isPresent();
    }

    @Override
    public List<Map<String, Object>> history(String keycloakId) {
        var history = new ArrayList<Map<String, Object>>();
        for (int first = 0; ; first += PAGE) {
            var page =
                    admin.get()
                            .uri(
                                    "/admin/realms/{realm}/events?user={id}&first={first}&max={max}",
                                    keycloak.realm(),
                                    keycloakId,
                                    first,
                                    PAGE)
                            .retrieve()
                            .body(LIST);
            for (var event : page) {
                history.add(entry(event.get("type"), event.get("time"), event.get("ipAddress")));
            }
            if (page.size() < PAGE) {
                break;
            }
        }
        sessions(keycloakId)
                .forEach(session ->
                        history.add(
                                entry(
                                        "OPEN_SESSION",
                                        session.get("start"),
                                        session.get("ipAddress"))));
        return history;
    }

    @Override
    public void lock(String keycloakId) {
        user(keycloakId)
                .ifPresent(user -> {
                    user.put("enabled", false);
                    ignoringMissing(() ->
                            admin.put()
                                    .uri(userPath(), keycloak.realm(), keycloakId)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .body(user)
                                    .retrieve()
                                    .toBodilessEntity());
                    ignoringMissing(() ->
                            admin.post()
                                    .uri(userPath() + "/logout", keycloak.realm(), keycloakId)
                                    .retrieve()
                                    .toBodilessEntity());
                });
    }

    @Override
    public void delete(String keycloakId) {
        ignoringMissing(() ->
                admin.delete()
                        .uri(userPath(), keycloak.realm(), keycloakId)
                        .retrieve()
                        .toBodilessEntity());
    }

    private Optional<Map<String, Object>> user(String keycloakId) {
        try {
            return Optional.of(
                    admin.get()
                            .uri(userPath(), keycloak.realm(), keycloakId)
                            .retrieve()
                            .body(OBJECT));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    private List<Map<String, Object>> sessions(String keycloakId) {
        try {
            return admin.get()
                    .uri(userPath() + "/sessions", keycloak.realm(), keycloakId)
                    .retrieve()
                    .body(LIST);
        } catch (HttpClientErrorException.NotFound e) {
            return List.of();
        }
    }

    private static String userPath() {
        return "/admin/realms/{realm}/users/{id}";
    }

    private static void ignoringMissing(Runnable call) {
        try {
            call.run();
        } catch (HttpClientErrorException.NotFound e) {
            // The account is already gone, which is what the caller wants.
        }
    }

    private static Map<String, Object> entry(Object type, Object time, Object ipAddress) {
        var entry = new LinkedHashMap<String, Object>();
        entry.put("event", type);
        entry.put("at", time(time));
        entry.put("ipAddress", ipAddress);
        return entry;
    }

    private static Instant time(Object milliseconds) {
        return milliseconds instanceof Number n ? Instant.ofEpochMilli(n.longValue()) : null;
    }

    /** If Keycloak refuses a token before its time, for example after a restore, gets a new one. */
    private ClientHttpResponse signIn(
            HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        request.getHeaders().setBearerAuth(accessToken());
        var response = execution.execute(request, body);
        if (response.getStatusCode() != HttpStatus.UNAUTHORIZED) {
            return response;
        }
        response.close();
        token = NONE;
        request.getHeaders().setBearerAuth(accessToken());
        return execution.execute(request, body);
    }

    private String accessToken() {
        var current = token;
        if (Instant.now().isBefore(current.refreshAt())) {
            return current.value();
        }
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", keycloak.clientId());
        form.add("client_secret", keycloak.clientSecret());
        var response =
                client.post()
                        .uri("/realms/{realm}/protocol/openid-connect/token", keycloak.realm())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve()
                        .body(OBJECT);
        long lifetime = ((Number) response.get("expires_in")).longValue();
        var renewed =
                new Token(
                        (String) response.get("access_token"),
                        Instant.now().plusSeconds(Math.max(lifetime - 30, 0)));
        token = renewed;
        return renewed.value();
    }
}
