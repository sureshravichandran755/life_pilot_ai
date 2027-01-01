package com.lifepilot.core.account.internal;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param sharedWith companies that process personal data for us, listed in every export
 */
@ConfigurationProperties("lifepilot.account")
record AccountProperties(int exportsPerDay, List<Company> sharedWith) {

    record Company(String name, String purpose) {}

    AccountProperties {
        sharedWith = sharedWith == null ? List.of() : List.copyOf(sharedWith);
    }
}
