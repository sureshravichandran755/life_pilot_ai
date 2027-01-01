package com.lifepilot.core;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lifepilot.fixture.FixtureApplication;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.core.Violations;

class ModularityTest {

    @Test
    void modulesUseEachOtherOnlyThroughPublicPackages() {
        ApplicationModules.of(CoreApplication.class).verify();
    }

    @Test
    void aBoundaryViolationIsDetected() {
        var modules = ApplicationModules.of(FixtureApplication.class, location -> true);

        assertThatThrownBy(modules::verify)
                .isInstanceOf(Violations.class)
                .hasMessageContaining("Secret");
    }
}
