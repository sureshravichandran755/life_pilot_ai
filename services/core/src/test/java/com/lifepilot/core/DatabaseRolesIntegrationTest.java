package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DatabaseRolesIntegrationTest extends CoreIntegrationTest {

    private static final String INSUFFICIENT_PRIVILEGE = "42501";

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

    @Test
    void coreAndKeycloakCannotOpenEachOthersDatabase() {
        assertThat(mayConnect("lifepilot_app", "keycloak")).isFalse();
        assertThat(mayConnect("lifepilot_owner", "keycloak")).isFalse();
        assertThat(mayConnect("keycloak", "lifepilot")).isFalse();
        assertThat(mayConnect("keycloak", "keycloak")).isTrue();
    }

    private boolean mayConnect(String role, String database) {
        return jdbc.sql("SELECT has_database_privilege(:role, :database, 'CONNECT')")
                .param("role", role)
                .param("database", database)
                .query(Boolean.class)
                .single();
    }
}
