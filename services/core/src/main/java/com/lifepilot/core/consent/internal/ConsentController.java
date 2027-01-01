package com.lifepilot.core.consent.internal;

import com.lifepilot.core.consent.ConsentDecisions;
import com.lifepilot.core.consent.ConsentEvent;
import com.lifepilot.core.consent.ConsentState;
import com.lifepilot.core.consent.Consents;
import com.lifepilot.core.consent.Notice;
import com.lifepilot.core.consent.Notices;
import com.lifepilot.core.identity.CurrentUser;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class ConsentController {

    record Contact(String name, String email) {}

    record PrivacyNotices(Contact contact, List<Notice> notices) {}

    record ConsentList(List<ConsentState> current, List<ConsentEvent> history) {}

    record ConsentRequest(Boolean granted, String noticeVersion, String language) {}

    private final Notices notices;
    private final Consents consents;
    private final ConsentDecisions decisions;
    private final Contact contact;

    ConsentController(
            Notices notices,
            Consents consents,
            ConsentDecisions decisions,
            PrivacyProperties privacy) {
        this.notices = notices;
        this.consents = consents;
        this.decisions = decisions;
        this.contact = privacy.isComplete() ? new Contact(privacy.name(), privacy.email()) : null;
    }

    @GetMapping("/api/v1/privacy/notices")
    PrivacyNotices notices(@RequestParam(defaultValue = "en") String language) {
        return new PrivacyNotices(contact, notices.current(language));
    }

    @GetMapping("/api/v1/me/consents")
    ConsentList consents(CurrentUser user) {
        return new ConsentList(consents.current(user.id()), consents.history(user.id()));
    }

    @PutMapping("/api/v1/me/consents/{purpose}")
    ConsentState decide(
            CurrentUser user, @PathVariable String purpose, @RequestBody ConsentRequest request) {
        if (request.granted() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        state(user, purpose);
        if (request.granted()) {
            var language = request.language() == null ? "en" : request.language();
            decisions.grant(user.id(), purpose, request.noticeVersion(), language);
        } else {
            decisions.withdraw(user.id(), purpose);
        }
        return state(user, purpose);
    }

    private ConsentState state(CurrentUser user, String purpose) {
        return consents.current(user.id()).stream()
                .filter(state -> state.purpose().equals(purpose))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
