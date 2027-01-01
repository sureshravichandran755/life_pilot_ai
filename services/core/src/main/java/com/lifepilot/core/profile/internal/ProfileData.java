package com.lifepilot.core.profile.internal;

import com.lifepilot.core.profile.Profiles;
import com.lifepilot.core.userdata.PersonalData;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class ProfileData implements PersonalData {

    private final Profiles profiles;

    ProfileData(Profiles profiles) {
        this.profiles = profiles;
    }

    @Override
    public String name() {
        return Profiles.PURPOSE;
    }

    @Override
    public String purpose() {
        return Profiles.PURPOSE;
    }

    @Override
    public Set<String> tables() {
        return Set.of("profiles", "profile_sports");
    }

    @Override
    public Object export(UUID userId) {
        return profiles.stored(userId).orElse(null);
    }

    @Override
    public void erase(UUID userId) {
        profiles.erase(userId);
    }
}
