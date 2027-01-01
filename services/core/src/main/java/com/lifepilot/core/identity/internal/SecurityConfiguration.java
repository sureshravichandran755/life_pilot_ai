package com.lifepilot.core.identity.internal;

import com.lifepilot.core.system.ProblemException;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import jakarta.servlet.DispatcherType;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Duration;
import java.util.Collection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationEntryPointFailureHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Everything needs a valid access token, except the endpoints listed here. */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    private static final String[] PUBLIC = {
        "/api/v1/system/info", "/api/v1/system/service-keys", "/api/v1/privacy/notices"
    };

    private static final int MAX_KEY_SET_BYTES = 100_000;
    private static final Duration OUTAGE_TOLERANCE = Duration.ofHours(1);

    @Bean
    SecurityFilterChain security(
            HttpSecurity http, HandlerExceptionResolver handlerExceptionResolver) throws Exception {
        AuthenticationEntryPoint refuse =
                (request, response, cause) ->
                        handlerExceptionResolver.resolveException(
                                request,
                                response,
                                null,
                                // Keycloak's keys could not be fetched: the token may be fine.
                                cause instanceof AuthenticationServiceException
                                        ? ProblemException.temporarilyUnavailable()
                                        : ProblemException.unauthenticated());
        var failureHandler = new AuthenticationEntryPointFailureHandler(refuse);
        failureHandler.setRethrowAuthenticationServiceException(false);

        return http.authorizeHttpRequests(requests ->
                        requests.dispatcherTypeMatchers(DispatcherType.ERROR)
                                .permitAll()
                                .requestMatchers(HttpMethod.GET, "/health/**")
                                .permitAll()
                                .requestMatchers(HttpMethod.GET, PUBLIC)
                                .permitAll()
                                .anyRequest()
                                .authenticated())
                .oauth2ResourceServer(server ->
                        server.authenticationEntryPoint(refuse)
                                .jwt(jwt -> {})
                                .withObjectPostProcessor(
                                        new ObjectPostProcessor<BearerTokenAuthenticationFilter>() {
                                            @Override
                                            public <O extends BearerTokenAuthenticationFilter>
                                                    O postProcess(O filter) {
                                                filter.setAuthenticationFailureHandler(
                                                        failureHandler);
                                                return filter;
                                            }
                                        }))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(refuse))
                // There are no cookies or server sessions, so CSRF does not apply.
                .csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .build();
    }

    @Bean
    JwtDecoder accessTokens(KeycloakProperties keycloak) throws MalformedURLException {
        var certificates =
                keycloak.url() + "/realms/" + keycloak.realm() + "/protocol/openid-connect/certs";
        var retriever =
                new DefaultResourceRetriever(
                        (int) keycloak.connectTimeout().toMillis(),
                        (int) keycloak.readTimeout().toMillis(),
                        MAX_KEY_SET_BYTES);
        // Known keys keep working through a short Keycloak outage. Tokens still expire as usual.
        var keys =
                JWKSourceBuilder.create(URI.create(certificates).toURL(), retriever)
                        .outageTolerant(OUTAGE_TOLERANCE.toMillis())
                        .build();
        var decoder = NimbusJwtDecoder.withJwkSource(keys).build();
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(keycloak.issuer()),
                        new JwtClaimValidator<Collection<String>>(
                                JwtClaimNames.AUD,
                                audience ->
                                        audience != null && audience.contains(keycloak.audience())),
                        // Keycloak already refuses unverified addresses. This is a second check.
                        new JwtClaimValidator<Boolean>("email_verified", Boolean.TRUE::equals)));
        return decoder;
    }
}
