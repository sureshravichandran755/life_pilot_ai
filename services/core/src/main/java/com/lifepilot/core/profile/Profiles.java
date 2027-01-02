package com.lifepilot.core.profile;

import com.lifepilot.core.audit.AuditLog;
import com.lifepilot.core.consent.ConsentGuard;
import com.lifepilot.core.profile.Profile.Level;
import com.lifepilot.core.profile.Profile.Mode;
import com.lifepilot.core.profile.Profile.Sport;
import com.lifepilot.core.userdata.UserTransactions;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class Profiles {

    /** The consent purpose, and the name of this data in exports. */
    public static final String PURPOSE = "profile";

    private final JdbcClient jdbc;
    private final UserTransactions transactions;
    private final ConsentGuard consent;
    private final AuditLog audit;

    Profiles(JdbcClient jdbc, UserTransactions transactions, ConsentGuard consent, AuditLog audit) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.consent = consent;
        this.audit = audit;
    }

    /** Empty if the user never saved a profile. Needs consent. */
    public Optional<Profile> find(UUID userId) {
        return transactions.call(
                userId,
                () -> {
                    consent.require(userId, PURPOSE);
                    return stored(userId);
                });
    }

    /** Replaces the whole profile. Needs consent. */
    public void save(UUID userId, Profile profile) {
        transactions.run(
                userId,
                () -> {
                    consent.require(userId, PURPOSE);
                    jdbc.sql(
                                    """
                                    INSERT INTO profiles (user_id, name, mode)
                                    VALUES (:user, :name, :mode)
                                    ON CONFLICT (user_id) DO UPDATE
                                    SET name = excluded.name, mode = excluded.mode, saved_at = now()
                                    """)
                            .param("user", userId)
                            .param("name", profile.name())
                            .param("mode", stored(profile.mode()))
                            .update();
                    jdbc.sql("DELETE FROM profile_sports WHERE user_id = :user")
                            .param("user", userId)
                            .update();
                    int position = 1;
                    for (var sport : profile.sports()) {
                        add(userId, position++, sport);
                    }
                    audit.userDid(userId, "profile.saved", null);
                });
    }

    /** For exports. Works without consent, because users may always see their own data. */
    public Optional<Profile> stored(UUID userId) {
        return transactions.call(
                userId,
                () ->
                        jdbc.sql("SELECT name, mode FROM profiles WHERE user_id = :user")
                                .param("user", userId)
                                .query((row, n) ->
                                        new Profile(
                                                row.getString("name"),
                                                parse(Mode.class, row.getString("mode")),
                                                sports(userId)))
                                .optional());
    }

    public void erase(UUID userId) {
        transactions.run(
                userId,
                () ->
                        jdbc.sql("DELETE FROM profiles WHERE user_id = :user")
                                .param("user", userId)
                                .update());
    }

    private List<Sport> sports(UUID userId) {
        return jdbc.sql(
                        """
                        SELECT sport, other_name, level FROM profile_sports
                        WHERE user_id = :user ORDER BY position
                        """)
                .param("user", userId)
                .query((row, n) ->
                        new Sport(
                                row.getString("sport"),
                                row.getString("other_name"),
                                parse(Level.class, row.getString("level"))))
                .list();
    }

    private void add(UUID userId, int position, Sport sport) {
        jdbc.sql(
                        """
                        INSERT INTO profile_sports (user_id, position, sport, other_name, level)
                        VALUES (:user, :position, :sport, :otherName, :level)
                        """)
                .param("user", userId)
                .param("position", position)
                .param("sport", sport.code())
                .param("otherName", sport.otherName())
                .param("level", stored(sport.level()))
                .update();
    }

    private static String stored(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
    }
}
