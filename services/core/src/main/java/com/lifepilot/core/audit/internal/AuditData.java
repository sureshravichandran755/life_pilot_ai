package com.lifepilot.core.audit.internal;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.userdata.PersonalData;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class AuditData implements PersonalData {

    private final AuditLog audit;

    AuditData(AuditLog audit) {
        this.audit = audit;
    }

    @Override
    public String name() {
        return "activity";
    }

    @Override
    public String purpose() {
        return ACCOUNT;
    }

    @Override
    public Set<String> tables() {
        return Set.of("audit_events");
    }

    @Override
    public Object export(UUID userId) {
        return audit.page(userId, Long.MAX_VALUE, Integer.MAX_VALUE);
    }

    @Override
    public void erase(UUID userId) {
        // Core may not delete audit entries. The database function erase_current_user() does.
    }
}
