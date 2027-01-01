package com.lifepilot.core.consent;

import com.lifepilot.core.identity.Users;
import com.lifepilot.core.jobs.Job;
import com.lifepilot.core.jobs.JobQueue;
import com.lifepilot.core.system.ProblemException;
import com.lifepilot.core.userdata.PersonalData;
import com.lifepilot.core.userdata.UserTransactions;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** The user's own decisions. Withdrawing erases the purpose's data in the background. */
@Component
public class ConsentDecisions {

    /** Job that erases one purpose's data. Its payload has the key "purpose". */
    public static final String ERASURE_JOB = "purpose-erasure";

    private final Consents consents;
    private final Users users;
    private final UserTransactions transactions;
    private final JobQueue jobs;

    ConsentDecisions(Consents consents, Users users, UserTransactions transactions, JobQueue jobs) {
        this.consents = consents;
        this.users = users;
        this.transactions = transactions;
        this.jobs = jobs;
    }

    /** Refused while data from an earlier consent is being erased, or new data would go too. */
    public void grant(UUID userId, String purpose, String noticeVersion, String language) {
        transactions.run(
                userId,
                () -> {
                    lock(userId);
                    if (jobs.contains(ERASURE_JOB, erasure(userId, purpose))) {
                        throw ProblemException.temporarilyUnavailable();
                    }
                    consents.grant(userId, purpose, noticeVersion, language);
                });
    }

    /** Stops processing at once. */
    public void withdraw(UUID userId, String purpose) {
        if (purpose.equals(PersonalData.ACCOUNT)) {
            throw new ProblemException(
                    HttpStatus.CONFLICT,
                    "account-deletion-required",
                    "An account cannot exist without this. You can delete your account instead");
        }
        transactions.run(
                userId,
                () -> {
                    lock(userId);
                    if (consents.withdraw(userId, purpose)) {
                        jobs.add(ERASURE_JOB, erasure(userId, purpose));
                    }
                });
    }

    /** One decision at a time, and none once the account is being deleted. */
    private void lock(UUID userId) {
        if (!users.lockIfActive(userId)) {
            throw ProblemException.unauthenticated();
        }
    }

    private static Job erasure(UUID userId, String purpose) {
        return new Job(userId, Map.of("purpose", purpose));
    }
}
