package com.lifepilot.core.consent;

import java.time.Instant;

/** One past decision. See contracts/openapi/core.yaml. */
public record ConsentEvent(
        String purpose,
        boolean granted,
        String noticeVersion,
        String language,
        Instant decidedAt) {}
