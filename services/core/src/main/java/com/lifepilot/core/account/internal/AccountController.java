package com.lifepilot.core.account.internal;

import com.lifepilot.core.audit.AuditEntry;
import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.identity.CurrentUser;
import com.lifepilot.core.identity.RecentSignIn;
import com.lifepilot.core.identity.SignedIn;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class AccountController {

    record Account(UUID id, String status, Instant createdAt) {}

    record RegistrationRequest(Boolean adultConfirmed, String noticeVersion, String language) {}

    record ActivityPage(List<AuditEntry> entries, Long next) {}

    record DeletionRequest(Boolean confirmed) {}

    record Deletion(String status, List<String> erased, List<String> kept, Instant keptUntil) {}

    private final Registration registration;
    private final DataExport export;
    private final AccountDeletion deletion;
    private final PersonalDataRegistry personalData;
    private final RecentSignIn recentSignIn;
    private final AuditLog audit;

    AccountController(
            Registration registration,
            DataExport export,
            AccountDeletion deletion,
            PersonalDataRegistry personalData,
            RecentSignIn recentSignIn,
            AuditLog audit) {
        this.registration = registration;
        this.export = export;
        this.deletion = deletion;
        this.personalData = personalData;
        this.recentSignIn = recentSignIn;
        this.audit = audit;
    }

    @PostMapping("/api/v1/registration")
    ResponseEntity<Account> register(SignedIn signedIn, @RequestBody RegistrationRequest request) {
        var result =
                registration.register(
                        signedIn.keycloakId(),
                        Boolean.TRUE.equals(request.adultConfirmed()),
                        request.noticeVersion(),
                        request.language());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(account(result.user().id(), result.user().createdAt()));
    }

    @GetMapping("/api/v1/me")
    Account me(CurrentUser user) {
        return account(user.id(), user.createdAt());
    }

    @GetMapping("/api/v1/me/activity")
    ActivityPage activity(
            CurrentUser user,
            @RequestParam(defaultValue = "" + Long.MAX_VALUE) long before,
            @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var entries = audit.page(user.id(), before, limit);
        return new ActivityPage(entries, entries.size() < limit ? null : entries.getLast().id());
    }

    @PostMapping("/api/v1/me/export")
    ResponseEntity<DataExport.Export> export(CurrentUser user) {
        recentSignIn.require(user, "data.exported");
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"lifepilot-data.json\"")
                .body(export.create(user.id()));
    }

    @PostMapping("/api/v1/me/deletion")
    ResponseEntity<Deletion> delete(CurrentUser user, @RequestBody DeletionRequest request) {
        if (!Boolean.TRUE.equals(request.confirmed())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        recentSignIn.require(user, "deletion.requested");
        var eraseAfter = deletion.request(user);
        var kept = personalData.keptNames();
        return ResponseEntity.accepted()
                .body(
                        new Deletion(
                                "deleting",
                                personalData.erasedNames(),
                                kept,
                                kept.isEmpty() ? null : eraseAfter));
    }

    private static Account account(UUID id, Instant createdAt) {
        return new Account(id, "active", createdAt);
    }
}
