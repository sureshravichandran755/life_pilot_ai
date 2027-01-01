package com.lifepilot.core.audit;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;

/** See ActivityPage in contracts/openapi/core.yaml. */
public record AuditEntry(
        @JsonIgnore long id,
        String action,
        String detail,
        String result,
        String traceId,
        Instant at) {}
