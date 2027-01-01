package com.lifepilot.core.account.internal;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.consent.Consents;
import com.lifepilot.core.identity.SignInAccounts;
import com.lifepilot.core.identity.User;
import com.lifepilot.core.identity.Users;
import com.lifepilot.core.system.ProblemException;
import com.lifepilot.core.userdata.PersonalData;
import com.lifepilot.core.userdata.UserTransactions;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

@Component
class Registration {

    record Result(User user, boolean created) {}

    private final Users users;
    private final SignInAccounts signIn;
    private final Consents consents;
    private final UserTransactions transactions;
    private final AuditLog audit;

    Registration(
            Users users,
            SignInAccounts signIn,
            Consents consents,
            UserTransactions transactions,
            AuditLog audit) {
        this.users = users;
        this.signIn = signIn;
        this.consents = consents;
        this.transactions = transactions;
        this.audit = audit;
    }

    Result register(
            String keycloakId, boolean adultConfirmed, String noticeVersion, String language) {
        var existing = active(keycloakId);
        if (existing.isPresent()) {
            return new Result(existing.get(), false);
        }
        if (!adultConfirmed) {
            throw new ProblemException(
                    HttpStatus.BAD_REQUEST,
                    "adult-confirmation-required",
                    "LifePilot AI is for people aged 18 or over");
        }
        requireUsableSignIn(keycloakId);
        var id = UUID.randomUUID();
        try {
            transactions.run(
                    id,
                    () -> {
                        users.add(id, keycloakId);
                        audit.userDid(id, "account.registered", null);
                        consents.grant(id, PersonalData.ACCOUNT, noticeVersion, language);
                    });
        } catch (DuplicateKeyException e) {
            // Two requests at once: the other one registered the user.
            return new Result(active(keycloakId).orElseThrow(), false);
        }
        return new Result(active(keycloakId).orElseThrow(), true);
    }

    private Optional<User> active(String keycloakId) {
        var user = users.find(keycloakId);
        if (user.isPresent() && !user.get().active()) {
            throw ProblemException.unauthenticated();
        }
        return user;
    }

    /**
     * A token stays valid for a few minutes after its account is deleted. Without this check, it
     * could create a new record for an account that no longer exists.
     */
    private void requireUsableSignIn(String keycloakId) {
        try {
            if (!signIn.isUsable(keycloakId)) {
                throw ProblemException.unauthenticated();
            }
        } catch (RestClientException e) {
            throw ProblemException.temporarilyUnavailable();
        }
    }
}
