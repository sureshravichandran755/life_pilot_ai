package com.lifepilot.core.consent.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** The person who answers questions about personal data. Required before the pilot. */
@ConfigurationProperties("lifepilot.privacy.contact")
record PrivacyProperties(String name, String email) {

    boolean isComplete() {
        return name != null && !name.isBlank() && email != null && !email.isBlank();
    }
}
