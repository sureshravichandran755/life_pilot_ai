package com.lifepilot.core.profile.internal;

import com.lifepilot.core.identity.CurrentUser;
import com.lifepilot.core.profile.Profile;
import com.lifepilot.core.profile.Profiles;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProfileController {

    record Sports(List<SportList.Entry> sports) {}

    private static final Profile EMPTY = new Profile(null, Profile.Mode.NORMAL, List.of());

    private final Profiles profiles;
    private final SportList sports;

    ProfileController(Profiles profiles, SportList sports) {
        this.profiles = profiles;
        this.sports = sports;
    }

    @GetMapping("/api/v1/sports")
    Sports sports() {
        return new Sports(sports.all());
    }

    @GetMapping("/api/v1/me/profile")
    Profile profile(CurrentUser user) {
        return profiles.find(user.id()).orElse(EMPTY);
    }

    @PutMapping("/api/v1/me/profile")
    Profile save(CurrentUser user, @RequestBody Profile request) {
        var profile = ProfileRules.check(request, sports.codes());
        profiles.save(user.id(), profile);
        return profile;
    }
}
