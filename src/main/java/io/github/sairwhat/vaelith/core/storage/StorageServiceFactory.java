package io.github.sairwhat.vaelith.core.storage;

import io.github.sairwhat.vaelith.core.logging.VaelithLogger;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class StorageServiceFactory {
    private static final List<String> DEFAULT_MIGRATION_LOCATIONS = List.of("classpath:db/migration");

    private StorageServiceFactory() {
    }

    public static StorageService start(
            StorageConfiguration configuration,
            Path dataDirectory,
            Map<String, String> environment,
            VaelithLogger logger
    ) {
        return startWithMigrationLocations(
                configuration,
                dataDirectory,
                environment,
                logger,
                DEFAULT_MIGRATION_LOCATIONS
        );
    }

    static StorageService startWithMigrationLocations(
            StorageConfiguration configuration,
            Path dataDirectory,
            Map<String, String> environment,
            VaelithLogger logger,
            List<String> migrationLocations
    ) {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(dataDirectory, "dataDirectory");
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(logger, "logger");
        Objects.requireNonNull(migrationLocations, "migrationLocations");
        if (migrationLocations.isEmpty()) {
            throw new IllegalArgumentException("At least one migration location is required");
        }
        return new JdbcStorageService(configuration, dataDirectory, environment, logger, migrationLocations);
    }
}
