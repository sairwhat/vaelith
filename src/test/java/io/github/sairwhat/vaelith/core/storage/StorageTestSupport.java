package io.github.sairwhat.vaelith.core.storage;

import io.github.sairwhat.vaelith.core.logging.VaelithLogger;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

final class StorageTestSupport {
    static final List<String> TEST_MIGRATIONS = List.of(
            "classpath:db/migration",
            "classpath:db/test-migration"
    );
    static final StorageScope GLOBAL = StorageScope.global("tenant-a", "network-a");
    static final StorageScope GROUP = StorageScope.group("tenant-a", "network-a", "group-a");
    static final StorageScope LOCAL = StorageScope.local("tenant-a", "network-a", "server-a");

    private StorageTestSupport() {
    }

    static StorageConfiguration configuration(
            StorageProvider provider,
            Path sqliteFile,
            int workerThreads,
            int queueCapacity,
            String postgresJdbcUrl
    ) {
        return new StorageConfiguration(
                provider,
                sqliteFile,
                5_000,
                workerThreads,
                queueCapacity,
                postgresJdbcUrl,
                "vaelith",
                "VAELITH_TEST_POSTGRES_PASSWORD",
                StorageConfiguration.PostgresSslMode.DISABLE,
                5_000,
                30_000
        );
    }

    static StorageService startSqlite(Path dataDirectory, int workerThreads, int queueCapacity) {
        StorageConfiguration configuration = configuration(
                StorageProvider.SQLITE,
                Path.of("test.db"),
                workerThreads,
                queueCapacity,
                "jdbc:postgresql://127.0.0.1:54329/vaelith"
        );
        return StorageServiceFactory.startWithMigrationLocations(
                configuration,
                dataDirectory,
                Map.of(),
                logger(),
                TEST_MIGRATIONS
        );
    }

    static StorageService startPostgresql(
            Path dataDirectory,
            String jdbcUrl,
            String username,
            String password,
            int workerThreads,
            int queueCapacity
    ) {
        return startPostgresql(
                dataDirectory,
                jdbcUrl,
                username,
                password,
                workerThreads,
                queueCapacity,
                TEST_MIGRATIONS
        );
    }

    static StorageService startPostgresql(
            Path dataDirectory,
            String jdbcUrl,
            String username,
            String password,
            int workerThreads,
            int queueCapacity,
            List<String> migrationLocations
    ) {
        StorageConfiguration configuration = new StorageConfiguration(
                StorageProvider.POSTGRESQL,
                Path.of("unused.db"),
                5_000,
                workerThreads,
                queueCapacity,
                jdbcUrl,
                username,
                "VAELITH_TEST_POSTGRES_PASSWORD",
                StorageConfiguration.PostgresSslMode.DISABLE,
                5_000,
                30_000
        );
        return StorageServiceFactory.startWithMigrationLocations(
                configuration,
                dataDirectory,
                Map.of("VAELITH_TEST_POSTGRES_PASSWORD", password),
                logger(),
                migrationLocations
        );
    }

    static VaelithLogger logger() {
        return new VaelithLogger(Logger.getLogger("VaelithStorageTest"), "StorageTest");
    }

    static void awaitReady(StorageService service) throws Exception {
        service.ready().toCompletableFuture().get(30, TimeUnit.SECONDS);
    }

    static <T> T await(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get(30, TimeUnit.SECONDS);
    }

    static int insert(StorageTransaction transaction, String resourceKey, String payload) throws Exception {
        try (PreparedStatement statement = transaction.connection().prepareStatement(
                "INSERT INTO phase2_scope_probe "
                        + "(scope_type, tenant_id, network_id, scope_id, resource_key, payload) "
                        + "VALUES (?, ?, ?, ?, ?, ?)"
        )) {
            transaction.scopePredicate().bind(statement, 1);
            statement.setString(5, resourceKey);
            statement.setString(6, payload);
            return statement.executeUpdate();
        }
    }

    static String read(StorageTransaction transaction, String resourceKey) throws Exception {
        try (PreparedStatement statement = transaction.connection().prepareStatement(
                "SELECT payload FROM phase2_scope_probe WHERE "
                        + transaction.scopePredicate().sql()
                        + " AND resource_key = ?"
        )) {
            transaction.scopePredicate().bind(statement, 1);
            statement.setString(5, resourceKey);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? results.getString(1) : null;
            }
        }
    }

    static int revision(StorageTransaction transaction, String resourceKey) throws Exception {
        try (PreparedStatement statement = transaction.connection().prepareStatement(
                "SELECT revision FROM phase2_scope_probe WHERE "
                        + transaction.scopePredicate().sql()
                        + " AND resource_key = ?"
        )) {
            transaction.scopePredicate().bind(statement, 1);
            statement.setString(5, resourceKey);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? results.getInt(1) : -1;
            }
        }
    }

    static Throwable failureOf(CompletionStage<?> stage) throws Exception {
        try {
            stage.toCompletableFuture().get(30, TimeUnit.SECONDS);
        } catch (ExecutionException failure) {
            return failure.getCause();
        }
        throw new AssertionError("Expected asynchronous storage failure");
    }

    static void closeAndWait(StorageService service) throws Exception {
        service.close();
        service.shutdownComplete().toCompletableFuture().get(10, TimeUnit.SECONDS);
    }
}
