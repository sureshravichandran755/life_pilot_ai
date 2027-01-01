package com.lifepilot.core.profile.internal;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class SportList {

    /** For a sport that is not listed. The user types its name. */
    static final String OTHER = "other";

    record Entry(String code, String name) {}

    private final JdbcClient jdbc;

    SportList(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Entry> all() {
        return jdbc.sql("SELECT code, name FROM sports ORDER BY position")
                .query((row, n) -> new Entry(row.getString("code"), row.getString("name")))
                .list();
    }

    Set<String> codes() {
        return all().stream().map(Entry::code).collect(Collectors.toSet());
    }
}
