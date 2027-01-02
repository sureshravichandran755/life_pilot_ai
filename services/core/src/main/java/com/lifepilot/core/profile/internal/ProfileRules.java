package com.lifepilot.core.profile.internal;

import com.lifepilot.core.profile.Profile;
import com.lifepilot.core.profile.Profile.Mode;
import com.lifepilot.core.profile.Profile.Sport;
import com.lifepilot.core.system.ProblemException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Checks a profile before it is saved. No rule depends on a particular sport. */
final class ProfileRules {

    static final int MAX_SPORTS = 5;
    static final int MAX_NAME = 50;
    static final int MAX_OTHER_NAME = 40;

    private ProfileRules() {}

    /**
     * @return the profile without spaces around its names
     */
    static Profile check(Profile profile, Set<String> knownSports) {
        if (profile.mode() == null || profile.sports() == null) {
            throw invalid();
        }
        var name = text(profile.name(), MAX_NAME);
        var sports = profile.sports().stream().map(sport -> sport(sport, knownSports)).toList();
        if (sports.size() > MAX_SPORTS || hasDuplicates(sports)) {
            throw invalid();
        }
        if (profile.mode() == Mode.PLAYER && sports.isEmpty()) {
            throw new ProblemException(
                    HttpStatus.BAD_REQUEST, "sport-required", "Player needs at least one sport");
        }
        return new Profile(name, profile.mode(), sports);
    }

    private static Sport sport(Sport sport, Set<String> known) {
        if (sport == null || sport.level() == null || !known.contains(sport.code())) {
            throw invalid();
        }
        var otherName = text(sport.otherName(), MAX_OTHER_NAME);
        if (sport.code().equals(SportList.OTHER) != (otherName != null)) {
            throw invalid();
        }
        return new Sport(sport.code(), otherName, sport.level());
    }

    private static boolean hasDuplicates(List<Sport> sports) {
        var seen = new HashSet<String>();
        return sports.stream()
                .map(Sport::code)
                .filter(code -> !code.equals(SportList.OTHER))
                .anyMatch(code -> !seen.add(code));
    }

    private static String text(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        var text = value.strip();
        if (text.isEmpty()
                || text.codePointCount(0, text.length()) > maxLength
                || text.codePoints().anyMatch(Character::isISOControl)) {
            throw invalid();
        }
        return text;
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}
