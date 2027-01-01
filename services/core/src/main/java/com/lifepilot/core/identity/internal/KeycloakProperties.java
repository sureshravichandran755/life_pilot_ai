package com.lifepilot.core.identity.internal;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param issuer the address in tokens, as the app sees it
 * @param url where core reaches Keycloak, which can differ from the issuer
 */
@ConfigurationProperties("lifepilot.keycloak")
record KeycloakProperties(
        String issuer,
        URI url,
        String realm,
        String audience,
        String clientId,
        String clientSecret,
        Duration connectTimeout,
        Duration readTimeout) {

    /** Records print all values by default, which would expose the secret. */
    @Override
    public String toString() {
        return "KeycloakProperties[issuer=" + issuer + "]";
    }
}
