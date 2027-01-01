package com.lifepilot.core.identity.internal;

import com.lifepilot.core.identity.SignInAccounts;
import com.lifepilot.core.userdata.PersonalData;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
class IdentityData {

    /** The user record, together with the email address from Keycloak. */
    @Bean
    PersonalData accountData(JdbcClient jdbc, SignInAccounts accounts) {
        return new Section("account", Set.of("users")) {
            @Override
            public Object export(UUID userId) {
                var row =
                        jdbc.sql(
                                        "SELECT id, keycloak_id, created_at, adult_confirmed_at"
                                                + " FROM users WHERE id = :id")
                                .param("id", userId)
                                .query((rs, n) ->
                                        Map.of(
                                                "id",
                                                rs.getString("id"),
                                                "keycloakId",
                                                rs.getString("keycloak_id"),
                                                "createdAt",
                                                rs.getObject("created_at", OffsetDateTime.class)
                                                        .toInstant(),
                                                "adultConfirmedAt",
                                                rs.getObject(
                                                                "adult_confirmed_at",
                                                                OffsetDateTime.class)
                                                        .toInstant()))
                                .single();
                var account = new LinkedHashMap<String, Object>(row);
                accounts.find((String) row.get("keycloakId")).ifPresent(account::putAll);
                return account;
            }
        };
    }

    /** Lives in Keycloak only, which erases each entry after a year. */
    @Bean
    PersonalData signInData(JdbcClient jdbc, SignInAccounts accounts) {
        return new Section("sign-in-history", Set.of()) {
            @Override
            public Object export(UUID userId) {
                return jdbc.sql("SELECT keycloak_id FROM users WHERE id = :id")
                        .param("id", userId)
                        .query(String.class)
                        .optional()
                        .map(accounts::history)
                        .orElse(List.of());
            }
        };
    }

    private abstract static class Section implements PersonalData {

        private final String name;
        private final Set<String> tables;

        Section(String name, Set<String> tables) {
            this.name = name;
            this.tables = tables;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String purpose() {
            return ACCOUNT;
        }

        @Override
        public Set<String> tables() {
            return tables;
        }

        @Override
        public void erase(UUID userId) {
            // Done by Users.erase and SignInAccounts.delete at the end of an account deletion.
        }
    }
}
