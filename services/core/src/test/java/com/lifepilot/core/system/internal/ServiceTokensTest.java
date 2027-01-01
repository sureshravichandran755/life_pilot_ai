package com.lifepilot.core.system.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class ServiceTokensTest {

    @Test
    void tokensAreShortLivedAndOnlyForTheAiService() throws Exception {
        var tokens = new ServiceTokens("");
        var key = JWKSet.parse(tokens.publicKeys()).getKeys().getFirst().toECKey();
        var token = SignedJWT.parse(tokens.forAiService());
        var claims = token.getJWTClaimsSet();

        assertThat(token.verify(new ECDSAVerifier(key))).isTrue();
        assertThat(token.getHeader().getKeyID()).isEqualTo(key.getKeyID());
        assertThat(claims.getAudience()).containsExactly("lifepilot-ai");
        assertThat(
                        Duration.between(
                                claims.getIssueTime().toInstant(),
                                claims.getExpirationTime().toInstant()))
                .isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void onlyThePublicPartOfTheKeyIsPublished() throws Exception {
        var key = new ECKeyGenerator(Curve.P_256).generate();
        var published = JWKSet.parse(new ServiceTokens(key.toJSONString()).publicKeys()).getKeys();

        assertThat(published).singleElement().matches(jwk -> !jwk.isPrivate());
        assertThat(published.getFirst().toECKey().getX()).isEqualTo(key.getX());
        assertThat(new ServiceTokens(key.toJSONString()).publicKeys().toString())
                .doesNotContain(key.getD().toString());
    }
}
