package io.github.sairwhat.vaelith.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.GLOBAL;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.GROUP;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.LOCAL;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.await;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.awaitReady;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.insert;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.read;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.revision;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.startPostgresql;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Testcontainers
class PostgresqlStorageIntegrationTest {
    private static final String POSTGRES_IMAGE = "postgres:18.7-alpine3.23";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(POSTGRES_IMAGE)
            .withDatabaseName("vaelith")
            .withUsername("vaelith")
            .withPassword("test-container-password");

    @TempDir
    Path temporaryDirectory;

    @Test
    void migratesTransactionsScopesConcurrencyAndRestartAgainstRealPostgresql() throws Exception {
        String jdbcUrl = POSTGRES.getJdbcUrl().split("\\?", 2)[0];
        StorageService service = startPostgresql(
                temporaryDirectory,
                jdbcUrl,
                POSTGRES.getUsername(),
                POSTGRES.getPassword(),
                4,
                128
        );
        awaitReady(service);
        try {
            await(service.transaction(GLOBAL, transaction -> insert(transaction, "shared", "global")));
            await(service.transaction(GROUP, transaction -> insert(transaction, "shared", "group")));
            await(service.transaction(LOCAL, transaction -> insert(transaction, "shared", "local")));
            assertEquals("global", await(service.transaction(GLOBAL, tx -> read(tx, "shared"))));
            assertEquals("group", await(service.transaction(GROUP, tx -> read(tx, "shared"))));
            assertEquals("local", await(service.transaction(LOCAL, tx -> read(tx, "shared"))));
            assertNull(await(service.transaction(
                    StorageScope.local("tenant-other", "network-a", "server-a"),
                    tx -> read(tx, "shared")
            )));

            var rollback = service.transaction(GLOBAL, transaction -> {
                insert(transaction, "rollback", "temporary");
                throw new IllegalStateException("rollback-test");
            });
            assertThrows(Exception.class, () -> await(rollback));
            assertNull(await(service.transaction(GLOBAL, tx -> read(tx, "rollback"))));

            await(service.transaction(GLOBAL, tx -> insert(tx, "counter", "counter")));
            List<CompletableFuture<Void>> writes = new ArrayList<>();
            for (int index = 0; index < 40; index++) {
                writes.add(service.<Void>transaction(GLOBAL, transaction -> {
                    try (PreparedStatement statement = transaction.connection().prepareStatement(
                            "UPDATE phase2_scope_probe SET revision = revision + 1 WHERE "
                                    + transaction.scopePredicate().sql()
                                    + " AND resource_key = ?"
                    )) {
                        transaction.scopePredicate().bind(statement, 1);
                        statement.setString(5, "counter");
                        statement.executeUpdate();
                    }
                    return null;
                }).toCompletableFuture());
            }
            CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
            int finalRevision = await(service.transaction(GLOBAL, tx -> revision(tx, "counter")));
            assertEquals(40, finalRevision);

            StorageTestSupport.closeAndWait(service);
            service = startPostgresql(
                    temporaryDirectory,
                    jdbcUrl,
                    POSTGRES.getUsername(),
                    POSTGRES.getPassword(),
                    4,
                    128
            );
            awaitReady(service);
            assertEquals("global", await(service.transaction(GLOBAL, tx -> read(tx, "shared"))));
        } finally {
            StorageTestSupport.closeAndWait(service);
        }
    }
}
