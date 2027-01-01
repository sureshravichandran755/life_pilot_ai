package com.lifepilot.core.consent;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class Notices {

    private final JdbcClient jdbc;

    Notices(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The newest notice for each purpose, in English if there is no translation. */
    public List<Notice> current(String language) {
        return jdbc.sql(
                        """
                        SELECT DISTINCT ON (purpose) purpose, number, language, title, body
                        FROM notices n
                        WHERE language IN (:language, 'en')
                          AND number = (SELECT max(number) FROM notices WHERE purpose = n.purpose)
                        ORDER BY purpose, language = :language DESC
                        """)
                .param("language", language)
                .query((row, n) ->
                        new Notice(
                                row.getString("purpose"),
                                version(row.getString("purpose"), row.getInt("number")),
                                row.getString("language"),
                                row.getString("title"),
                                row.getString("body"),
                                row.getInt("number")))
                .list();
    }

    /** Empty if the version is outdated or was never published in this language. */
    Optional<Notice> ifCurrent(String purpose, String version, String language) {
        return current(language).stream()
                .filter(notice -> notice.purpose().equals(purpose))
                .filter(notice -> notice.version().equals(version))
                .filter(notice -> notice.language().equals(language))
                .findFirst();
    }

    static String version(String purpose, int number) {
        return purpose + "-" + number;
    }
}
