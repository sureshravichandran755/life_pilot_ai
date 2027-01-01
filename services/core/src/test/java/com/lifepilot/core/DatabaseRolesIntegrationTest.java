package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@Tag("integration")
@SpringBootTest
@Import(PostgresConfiguration.class)
class DatabaseRolesIntegrationTest {

    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    @Autowired JdbcClient jdbc;

    @Test
    void coreRunsAsTheRestrictedRole() {
        assertThat(jdbc.sql("SELECT current_user").query(String.class).single())
                .isEqualTo("lifepilot_app");
        var role =
                jdbc.sql(
                                "SELECT rolsuper, rolbypassrls, rolcreaterole, rolcreatedb"
                                        + " FROM pg_roles WHERE rolname = current_user")
                        .query()
                        .singleRow();
        assertThat(role.values()).containsOnly(false);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "CREATE TABLE intruder (id int)",
                "CREATE SCHEMA intruder",
                "ALTER TABLE flyway_schema_history ADD COLUMN intruder int",
                "SELECT * FROM flyway_schema_history",
                "SET ROLE lifepilot_owner"
            })
    void theRestrictedRoleCannotTouchTheSchema(String sql) {
        assertThatThrownBy(() -> jdbc.sql(sql).update())
                .rootCause()
                .isInstanceOfSatisfying(
                        SQLException.class,
                        e -> assertThat(e.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }
}
