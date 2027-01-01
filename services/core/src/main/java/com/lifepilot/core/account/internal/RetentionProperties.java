package com.lifepilot.core.account.internal;

import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * What happens to each type of personal data when it is erased from the product (ADR 0013).
 *
 * @param period how long the locked copy is kept
 * @param rules one rule for every type of personal data
 */
@ConfigurationProperties("lifepilot.retention")
record RetentionProperties(Period period, Map<String, Rule> rules) {

    enum Rule {
        /** Goes into the locked copy. */
        COPY,
        /** Stays where it is until it expires there. Users are told that it is kept. */
        EXPIRE,
        /** Erased at once, without a copy. */
        ERASE
    }

    Rule rule(String dataType) {
        return rules.get(dataType);
    }

    Instant eraseAfter(Instant deletedAt) {
        return deletedAt.atOffset(ZoneOffset.UTC).plus(period).toInstant();
    }
}
