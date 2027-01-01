package com.lifepilot.core.system.internal;

import com.lifepilot.core.system.ComponentState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class DatabaseProbe {

    private static final Logger log = LoggerFactory.getLogger(DatabaseProbe.class);

    private final JdbcClient jdbc;

    DatabaseProbe(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    ComponentState check() {
        try {
            jdbc.sql("SELECT 1").query(Integer.class).single();
            return ComponentState.UP;
        } catch (DataAccessException e) {
            log.warn("Database is unavailable: {}", e.getClass().getSimpleName());
            return ComponentState.DOWN;
        }
    }
}
