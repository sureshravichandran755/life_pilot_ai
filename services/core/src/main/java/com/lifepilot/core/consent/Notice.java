package com.lifepilot.core.consent;

import com.fasterxml.jackson.annotation.JsonIgnore;

/** See Notice in contracts/openapi/core.yaml. */
public record Notice(
        String purpose,
        String version,
        String language,
        String title,
        String text,
        @JsonIgnore int number) {}
