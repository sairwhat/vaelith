package io.github.sairwhat.vaelith.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.GLOBAL;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.GROUP;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.LOCAL;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.await;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.awaitReady;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.failureOf;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.insert;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.read;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.revision;
import static io.github.sairwhat.vaelith.core.storage.StorageTestSupport.startSqlite;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageIntegrationTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void migratesPersistsAcrossRestartAndIsolatesEveryScopeDimension() throws Exception {
        StorageService service = startSqlite(temporaryDirectory, 4, 128);
        awaitReady(service);
        assertEquals(StorageState.READY, service.state());
        try {
            StorageScope otherTenant = StorageScope.global("tenant-b", "network-a");
            StorageScope otherNetwork = StorageScope.global("tenant-a", "network-b");
            await(service.transaction(GLOBAL, transaction -> insert(transaction, "same-key", "global")));
            await(service.transaction(GROUP, transaction -> insert(transaction, "same-key", "group")));
            await(service.transaction(LOCAL, transaction -> insert(transaction, "same-key", "local")));
            await(service.transaction(otherTenant, transaction -> insert(transaction, "same-key", "tenant")));
            await(service.transaction(otherNetwork, transaction -> insert(transaction, "same-key", "network")));

            assertEquals("global", await(service.transaction(
                    GLOBAL, transaction -> read(transaction, "same-key")
            )));
            assertEquals("group", await(service.transaction(
                    GROUP, transaction -> read(transaction, "same-key")
            )));
            assertEquals("local", await(service.transaction(
                    LOCAL, transaction -> read(transaction, "same-key")
            )));
            assertEquals("tenant", await(service.transaction(
                    otherTenant, transaction -> read(transaction, "same-key")
            )));
            assertEquals("network", await(service.transaction(
                    otherNetwork, transaction -> read(transaction, "same-key")
            )));
            assertNull(await(service.transaction(
                    StorageScope.group("tenant-a", "network-a", "group-other"),
                    transaction -> read(transaction, "same-key")
            )));

            List<String> versions = await(service.transaction(GLOBAL, transaction -> {
                List<String> applied = new ArrayList<>();
                try (Statement statement = transaction.connection().createStatement();
                     ResultSet results = statement.executeQuery(
                             "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank"
                     )) {
                    while (results.next()) {
                        applied.add(results.getString(1));
                    }
                }
                return applied;
            }));
            assertEquals(List.of("1", "2", "100", "101"), versions);

            StorageTestSupport.closeAndWait(service);
            service = startSqlite(temporaryDirectory, 4, 128);
            awaitReady(service);
            assertEquals("global", await(service.transaction(
                    GLOBAL, transaction -> read(transaction, "same-key")
            )));
            int appliedCount = await(service.transaction(GLOBAL, transaction -> {
                try (Statement statement = transaction.connection().createStatement();
                     ResultSet results = statement.executeQuery(
                             "SELECT COUNT(*) FROM flyway_schema_history WHERE success = true"
                     )) {
                    results.next();
                    return results.getInt(1);
                }
            }));
            assertEquals(4, appliedCount);
        } finally {
            StorageTestSupport.closeAndWait(service);
        }
    }

    @Test
    void rollsBackFailedTransactionsAndSerializesConcurrentSqliteWrites() throws Exception {
        StorageService service = startSqlite(temporaryDirectory, 8, 128);
        awaitReady(service);
        try {
            ExecutionException rollback = assertThrows(ExecutionException.class, () -> await(
                    service.transaction(GLOBAL, transaction -> {
                        insert(transaction, "rollback-key", "not-committed");
                        throw new IllegalStateException("rollback-test");
                    })
            ));
            assertInstanceOf(IllegalStateException.class, rollback.getCause());
            assertNull(await(service.transaction(GLOBAL, transaction -> read(transaction, "rollback-key"))));

            await(service.transaction(GLOBAL, transaction -> insert(transaction, "counter", "counter")));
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
                        assertEquals(1, statement.executeUpdate());
                    }
                    return null;
                }).toCompletableFuture());
            }
            CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
            int finalRevision = await(service.transaction(GLOBAL, transaction -> revision(transaction, "counter")));
            assertEquals(40, finalRevision);
        } finally {
            StorageTestSupport.closeAndWait(service);
        }
    }

    @Test
    void rejectsMissingPostgresSecretWithoutLoggingOrEchoingIt() throws Exception {
        StorageConfiguration configuration = StorageTestSupport.configuration(
                StorageProvider.POSTGRESQL,
                Path.of("unused.db"),
                2,
                8,
                "jdbc:postgresql://127.0.0.1:54329/vaelith"
        );
        StorageService service = StorageServiceFactory.startWithMigrationLocations(
                configuration,
                temporaryDirectory,
                Map.of(),
                StorageTestSupport.logger(),
                StorageTestSupport.TEST_MIGRATIONS
        );
        try {
            Throwable failure = failureOf(service.ready());
            assertInstanceOf(StorageException.class, failure);
            assertFalse(failure.toString().contains("secret"));
            assertEquals(StorageState.FAILED, service.state());
        } finally {
            StorageTestSupport.closeAndWait(service);
        }
    }

    @Test
    void failsFastWhenPostgresProviderIsUnavailable() throws Exception {
        StorageService service = StorageTestSupport.startPostgresql(
                temporaryDirectory,
                "jdbc:postgresql://127.0.0.1:1/vaelith",
                "vaelith",
                "test-password",
                2,
                8
        );
        try {
            Throwable failure = failureOf(service.ready());
            assertInstanceOf(StorageException.class, failure);
            assertEquals(StorageState.FAILED, service.state());
        } finally {
            StorageTestSupport.closeAndWait(service);
        }
    }

    @Test
    void boundsQueueAndCancelsQueuedWorkOnNonBlockingShutdown() throws Exception {
        StorageService service = startSqlite(temporaryDirectory, 1, 1);
        awaitReady(service);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch neverReleased = new CountDownLatch(1);
        AtomicReference<Thread> callbackThread = new AtomicReference<>();

        var active = service.transaction(GLOBAL, transaction -> {
            callbackThread.set(Thread.currentThread());
            entered.countDown();
            neverReleased.await();
            return null;
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        assertFalse(callbackThread.get().isInterrupted());
        var queued = service.transaction(GLOBAL, transaction -> null);
        assertEquals(1, service.queuedTransactions());
        Throwable overloaded = failureOf(service.transaction(GLOBAL, transaction -> null));
        assertInstanceOf(StorageOverloadedException.class, overloaded);

        long started = System.nanoTime();
        service.close();
        long closeMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertTrue(closeMillis < 1_000, "close must not wait on the server thread");
        assertInstanceOf(StorageClosedException.class, failureOf(queued));
        assertInstanceOf(StorageClosedException.class,
                failureOf(service.transaction(GLOBAL, transaction -> null)));
        assertThrows(ExecutionException.class, () -> active.toCompletableFuture().get(5, TimeUnit.SECONDS));
        StorageTestSupport.closeAndWait(service);
    }
}
