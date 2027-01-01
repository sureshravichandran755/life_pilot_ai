package com.lifepilot.core.consent;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.identity.Users;
import com.lifepilot.core.system.ProblemException;
import com.lifepilot.core.userdata.UserTransactions;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Modules call this before they process data for a purpose, on every request. Before a write, call
 * it in the same transaction. A withdrawal then waits for the write, and erases what it saved.
 */
@Component
public class ConsentGuard {

    private final Consents consents;
    private final Users users;
    private final UserTransactions transactions;
    private final AuditLog audit;

    ConsentGuard(Consents consents, Users users, UserTransactions transactions, AuditLog audit) {
        this.consents = consents;
        this.users = users;
        this.transactions = transactions;
        this.audit = audit;
    }

    public void require(UUID userId, String purpose) {
        boolean allowed =
                transactions.call(
                        userId,
                        () -> {
                            users.holdRecord(userId);
                            return consents.current(userId).stream()
                                    .filter(state -> state.purpose().equals(purpose))
                                    .anyMatch(ConsentState::allowsProcessing);
                        });
        if (!allowed) {
            audit.refused(userId, "consent.required", purpose);
            throw new ProblemException(
                    HttpStatus.FORBIDDEN,
                    "consent-required",
                    "This needs your consent",
                    Map.of("purpose", purpose));
        }
    }
}
