package com.lifepilot.core.account.internal;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.identity.Users;
import com.lifepilot.core.system.ProblemException;
import com.lifepilot.core.userdata.UserTransactions;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/** Builds the export for one response. Nothing is stored on the server. */
@Component
class DataExport {

    private static final String ACTION = "data.exported";

    record Export(
            Instant exportedAt,
            Map<String, Object> data,
            List<AccountProperties.Company> sharedWith) {}

    private final Users users;
    private final PersonalDataRegistry personalData;
    private final AccountProperties properties;
    private final UserTransactions transactions;
    private final AuditLog audit;

    DataExport(
            Users users,
            PersonalDataRegistry personalData,
            AccountProperties properties,
            UserTransactions transactions,
            AuditLog audit) {
        this.users = users;
        this.personalData = personalData;
        this.properties = properties;
        this.transactions = transactions;
        this.audit = audit;
    }

    Export create(UUID userId) {
        try {
            return transactions.call(userId, () -> createLocked(userId));
        } catch (RestClientException e) {
            // An export without the sign-in data would look complete but not be.
            throw ProblemException.temporarilyUnavailable();
        }
    }

    private Export createLocked(UUID userId) {
        if (!users.lockIfActive(userId)) {
            throw ProblemException.unauthenticated();
        }
        var now = Instant.now();
        int today = audit.countSince(userId, ACTION, now.minus(Duration.ofDays(1)));
        if (today >= properties.exportsPerDay()) {
            audit.refused(userId, ACTION, "too-many-requests");
            throw new ProblemException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "too-many-requests",
                    "You can download your data again tomorrow");
        }
        audit.userDid(userId, ACTION, null);
        return new Export(now, personalData.export(userId), properties.sharedWith());
    }
}
