package com.lifepilot.core.account.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lifepilot.core.account.internal.RetentionProperties.Rule;
import com.lifepilot.core.userdata.PersonalData;
import java.time.Instant;
import java.time.Period;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PersonalDataRegistryTest {

    private record Type(String name) implements PersonalData {

        @Override
        public String purpose() {
            return ACCOUNT;
        }

        @Override
        public Set<String> tables() {
            return Set.of();
        }

        @Override
        public Object export(UUID userId) {
            return List.of();
        }

        @Override
        public void erase(UUID userId) {}
    }

    private static PersonalDataRegistry registry(Map<String, Rule> rules) {
        return new PersonalDataRegistry(
                List.of(new Type("meals"), new Type("sign-ins"), new Type("drafts")),
                new RetentionProperties(Period.ofYears(1), rules));
    }

    @Test
    void coreDoesNotStartWithoutARuleForEveryType() {
        assertThatThrownBy(() -> registry(Map.of("meals", Rule.COPY, "sign-ins", Rule.EXPIRE)))
                .hasMessageContaining("drafts");
    }

    @Test
    void usersAreToldWhatIsErasedAndWhatIsKept() {
        var registry =
                registry(
                        Map.of(
                                "meals", Rule.COPY,
                                "sign-ins", Rule.EXPIRE,
                                "drafts", Rule.ERASE));

        assertThat(registry.erasedNames()).containsExactly("drafts", "meals");
        assertThat(registry.keptNames()).containsExactly("meals", "sign-ins");
    }

    @Test
    void oneYearIncludesALeapDay() {
        var retention = new RetentionProperties(Period.ofYears(1), Map.of());
        assertThat(retention.eraseAfter(Instant.parse("2028-02-01T00:00:00Z")))
                .isEqualTo("2029-02-01T00:00:00Z");
    }
}
