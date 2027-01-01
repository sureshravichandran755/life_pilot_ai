package com.lifepilot.core.identity;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.system.ProblemException;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Protects sensitive actions: a stolen phone with an open session is not enough (RFC 9470). */
@Component
public class RecentSignIn {

    private final Duration maxAge;
    private final AuditLog audit;

    RecentSignIn(@Value("${lifepilot.identity.recent-sign-in}") Duration maxAge, AuditLog audit) {
        this.maxAge = maxAge;
        this.audit = audit;
    }

    public void require(CurrentUser user, String action) {
        if (user.signedInAt().isAfter(Instant.now().minus(maxAge))) {
            return;
        }
        audit.refused(user.id(), action, "recent-sign-in-required");
        throw new ProblemException(
                        HttpStatus.UNAUTHORIZED,
                        "recent-sign-in-required",
                        "Sign in again to continue")
                .withHeader(
                        HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer error=\"insufficient_user_authentication\", max_age=\""
                                + maxAge.toSeconds()
                                + "\"");
    }
}
