package com.lifepilot.core.account.internal;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.identity.CurrentUser;
import com.lifepilot.core.identity.SignInAccounts;
import com.lifepilot.core.identity.Users;
import com.lifepilot.core.jobs.Job;
import com.lifepilot.core.jobs.JobHandler;
import com.lifepilot.core.jobs.JobQueue;
import com.lifepilot.core.system.ProblemException;
import com.lifepilot.core.userdata.UserTransactions;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Locks the account during the request, then erases it in a background job. */
@Component
class AccountDeletion implements JobHandler {

    private final Users users;
    private final SignInAccounts signIn;
    private final PersonalDataRegistry personalData;
    private final RetainedRecords retained;
    private final RetentionProperties retention;
    private final UserTransactions transactions;
    private final JobQueue jobs;
    private final AuditLog audit;

    AccountDeletion(
            Users users,
            SignInAccounts signIn,
            PersonalDataRegistry personalData,
            RetainedRecords retained,
            RetentionProperties retention,
            UserTransactions transactions,
            JobQueue jobs,
            AuditLog audit) {
        this.users = users;
        this.signIn = signIn;
        this.personalData = personalData;
        this.retained = retained;
        this.retention = retention;
        this.transactions = transactions;
        this.jobs = jobs;
        this.audit = audit;
    }

    record Effect(List<String> erased, List<String> kept, Instant keptUntil) {}

    /** What a deletion at this moment would do. Changes nothing. */
    Effect preview() {
        return effect(retention.eraseAfter(Instant.now()));
    }

    Effect request(CurrentUser user) {
        var eraseAfter = retention.eraseAfter(Instant.now());
        transactions.run(
                user.id(),
                () -> {
                    if (!users.lockIfActive(user.id())) {
                        throw ProblemException.unauthenticated();
                    }
                    users.startDeletion(user.id());
                    audit.userDid(user.id(), "deletion.requested", null);
                    jobs.add(
                            type(),
                            new Job(
                                    user.id(),
                                    Map.of(
                                            "keycloakId",
                                            user.keycloakId(),
                                            "eraseAfter",
                                            eraseAfter.toString())));
                });
        return effect(eraseAfter);
    }

    private Effect effect(Instant eraseAfter) {
        var kept = personalData.keptNames();
        return new Effect(personalData.erasedNames(), kept, kept.isEmpty() ? null : eraseAfter);
    }

    @Override
    public String type() {
        return "account-deletion";
    }

    /** The user record is the progress marker: once it is gone, only Keycloak is left. */
    @Override
    public void handle(Job job) {
        var keycloakId = job.payload().get("keycloakId");
        var eraseAfter = Instant.parse(job.payload().get("eraseAfter"));
        signIn.lock(keycloakId);
        transactions.run(
                job.userId(),
                () -> {
                    if (users.exists(job.userId())) {
                        audit.systemDid(job.userId(), "account.erased", null);
                        retained.copy(job.userId(), personalData.all(), eraseAfter);
                        personalData.all().forEach(data -> data.erase(job.userId()));
                        users.erase(job.userId());
                    }
                });
        signIn.delete(keycloakId);
    }
}
