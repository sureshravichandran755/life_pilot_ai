package com.lifepilot.core.consent.internal;

import com.lifepilot.core.consent.Consents;
import com.lifepilot.core.userdata.PersonalData;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class ConsentData implements PersonalData {

    private final Consents consents;

    ConsentData(Consents consents) {
        this.consents = consents;
    }

    @Override
    public String name() {
        return "consents";
    }

    @Override
    public String purpose() {
        return ACCOUNT;
    }

    @Override
    public Set<String> tables() {
        return Set.of("consent_events");
    }

    @Override
    public Object export(UUID userId) {
        return consents.history(userId);
    }

    @Override
    public void erase(UUID userId) {
        // Core may not delete consents. The database function erase_current_user() does.
    }
}
