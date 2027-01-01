package com.lifepilot.core.account.internal;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.consent.ConsentDecisions;
import com.lifepilot.core.identity.Users;
import com.lifepilot.core.jobs.Job;
import com.lifepilot.core.jobs.JobHandler;
import com.lifepilot.core.userdata.UserTransactions;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Erases one purpose's data after the user withdrew consent for it. */
@Component
class PurposeErasure implements JobHandler {

    private final Users users;
    private final PersonalDataRegistry personalData;
    private final RetainedRecords retained;
    private final RetentionProperties retention;
    private final UserTransactions transactions;
    private final AuditLog audit;

    PurposeErasure(
            Users users,
            PersonalDataRegistry personalData,
            RetainedRecords retained,
            RetentionProperties retention,
            UserTransactions transactions,
            AuditLog audit) {
        this.users = users;
        this.personalData = personalData;
        this.retained = retained;
        this.retention = retention;
        this.transactions = transactions;
        this.audit = audit;
    }

    @Override
    public String type() {
        return ConsentDecisions.ERASURE_JOB;
    }

    @Override
    public void handle(Job job) {
        var userId = job.userId();
        var purpose = job.payload().get("purpose");
        transactions.run(
                userId,
                () -> {
                    // If the account is being deleted, that job erases everything.
                    if (!users.lockIfActive(userId)) {
                        return;
                    }
                    var types = personalData.forPurpose(purpose);
                    retained.copy(userId, types, retention.eraseAfter(Instant.now()));
                    types.forEach(data -> data.erase(userId));
                    audit.systemDid(userId, "purpose.erased", purpose);
                });
    }
}
