package com.lifepilot.core.consent;

import java.time.Instant;

/** The decision in force for one purpose. See contracts/openapi/core.yaml. */
public record ConsentState(
        String purpose,
        boolean granted,
        String noticeVersion,
        Instant decidedAt,
        boolean newConsentNeeded) {

    boolean allowsProcessing() {
        return granted && !newConsentNeeded;
    }
}
