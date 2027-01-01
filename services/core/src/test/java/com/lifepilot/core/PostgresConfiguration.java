package com.lifepilot.core;

import java.nio.file.Path;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/** Starts PostgreSQL with the same role scripts that compose.yaml uses. */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresConfiguration {

    public static final String OWNER_PASSWORD = "owner-test-password";
    public static final String APP_PASSWORD = "app-test-password";

    private static final Path INIT_SCRIPTS = Path.of("../../infra/postgres/init");

    @Bean(destroyMethod = "stop")
    PostgreSQLContainer postgres() {
        var image =
                DockerImageName.parse("pgvector/pgvector:0.8.7-pg18")
                        .asCompatibleSubstituteFor("postgres");
        var container =
                new PostgreSQLContainer(image)
                        .withEnv("LIFEPILOT_OWNER_PASSWORD", OWNER_PASSWORD)
                        .withEnv("LIFEPILOT_APP_PASSWORD", APP_PASSWORD)
                        .withEnv("KEYCLOAK_DB_PASSWORD", "keycloak-test-password")
                        .withCopyFileToContainer(
                                MountableFile.forHostPath(INIT_SCRIPTS, 0755),
                                "/docker-entrypoint-initdb.d");
        container.waitingFor(
                Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2));
        container.start();
        return container;
    }

    @Bean
    DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("LIFEPILOT_DB_URL", () -> url(postgres));
            registry.add("LIFEPILOT_OWNER_PASSWORD", () -> OWNER_PASSWORD);
            registry.add("LIFEPILOT_APP_PASSWORD", () -> APP_PASSWORD);
        };
    }

    public static String url(PostgreSQLContainer postgres) {
        return "jdbc:postgresql://%s:%d/lifepilot"
                .formatted(postgres.getHost(), postgres.getMappedPort(5432));
    }
}
