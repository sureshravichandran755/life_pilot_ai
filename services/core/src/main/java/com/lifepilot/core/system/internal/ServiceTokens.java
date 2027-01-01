package com.lifepilot.core.system.internal;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Proves to the AI service that a call comes from core. */
@Component
class ServiceTokens {

    private static final Duration LIFETIME = Duration.ofSeconds(60);

    private final ECKey key;

    /**
     * @param jwk a private P-256 key as a JSON Web Key. If empty, a new key is created at every
     *     start, which is only suitable for a single core instance.
     */
    ServiceTokens(@Value("${lifepilot.service-token.key}") String jwk)
            throws JOSEException, ParseException {
        var source = jwk.isBlank() ? new ECKeyGenerator(Curve.P_256).generate() : ECKey.parse(jwk);
        this.key = new ECKey.Builder(source).keyIDFromThumbprint().build();
    }

    String forAiService() {
        var now = Instant.now();
        var claims =
                new JWTClaimsSet.Builder()
                        .issuer("lifepilot-core")
                        .audience("lifepilot-ai")
                        .jwtID(UUID.randomUUID().toString())
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plus(LIFETIME)))
                        .build();
        var header = new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).build();
        var token = new SignedJWT(header, claims);
        try {
            token.sign(new ECDSASigner(key));
        } catch (JOSEException e) {
            throw new IllegalStateException("could not sign a service token", e);
        }
        return token.serialize();
    }

    Map<String, Object> publicKeys() {
        return new JWKSet(key.toPublicJWK()).toJSONObject();
    }
}
