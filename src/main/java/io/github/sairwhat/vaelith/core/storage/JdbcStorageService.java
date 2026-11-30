package io.github.sairwhat.vaelith.core.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import org.flywaydb.core.Flyway;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class JdbcStorageService implements StorageService {
    private static final ThreadLocal<Boolean> IN_TRANSACTION = ThreadLocal.withInitial(() -> false);

    private final Object lifecycleLock = new Object();
    private final StorageConfiguration configuration;
    private final Path dataDirectory;
    private final Map<String, String> environment;
    private final VaelithLogger logger;
    private final List<String> migrationLocations;
    private final CompletableFuture<Void> readiness = new CompletableFuture<>();
    private final CompletableFuture<Void> shutdown = new CompletableFuture<>();
    private final ThreadPoolExecutor executor;
    private volatile StorageState state = StorageState.STARTING;
    private DataSourceResources resources;

    JdbcStorageService(
            StorageConfiguration configuration,
            Path dataDirectory,
            Map<String, String> environment,
            VaelithLogger logger,
            List<String> migrationLocations
    ) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.dataDirectory = Objects.requireNonNull(dataDirectory, "dataDirectory").toAbsolutePath().normalize();
        this.environment = Map.copyOf(environment);
        this.logger = Objects.requireNonNull(logger, "logger");
        this.migrationLocations = List.copyOf(migrationLocations);

        int workerCount = configuration.effectiveWorkerThreads();
        executor = new ThreadPoolExecutor(
                workerCount,
                workerCount,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(configuration.maxQueuedTransactions()),
                new StorageThreadFactory(),
                new ThreadPoolExecutor.AbortPolicy()
        );
        try {
            executor.execute(this::initialize);
        } catch (RejectedExecutionException startupRejected) {
            state = StorageState.FAILED;
            readiness.completeExceptionally(new StorageException("Storage initialization could not be scheduled"));
            throw new StorageException("Storage initialization could not be scheduled", startupRejected);
        }
    }

    @Override
    public CompletionStage<Void> ready() {
        return readiness.minimalCompletionStage();
    }

    @Override
    public CompletionStage<Void> shutdownComplete() {
        return shutdown.minimalCompletionStage();
    }

    @Override
    public <T> CompletionStage<T> transaction(StorageScope scope, TransactionWork<T> work) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(work, "work");
        if (IN_TRANSACTION.get()) {
            return CompletableFuture.failedStage(
                    new IllegalStateException("Nested storage submissions from a transaction are not supported")
            );
        }
        StorageState current = state;
        if (current == StorageState.CLOSING || current == StorageState.CLOSED) {
            return CompletableFuture.failedStage(new StorageClosedException());
        }
        if (current == StorageState.FAILED) {
            return CompletableFuture.failedStage(new StorageException("Storage initialization failed"));
        }

        TransactionTask<T> task = new TransactionTask<>(scope, work);
        try {
            executor.execute(task);
        } catch (RejectedExecutionException rejected) {
            if (state == StorageState.CLOSING || state == StorageState.CLOSED) {
                task.fail(new StorageClosedException());
            } else {
                task.fail(new StorageOverloadedException());
            }
        }
        return task.result.minimalCompletionStage();
    }

    @Override
    public StorageState state() {
        return state;
    }

    @Override
    public int queuedTransactions() {
        int queued = 0;
        for (Runnable task : executor.getQueue()) {
            if (task instanceof TransactionTask<?>) {
                queued++;
            }
        }
        return queued;
    }

    @Override
    public void close() {
        DataSourceResources resourcesToClose;
        synchronized (lifecycleLock) {
            if (state == StorageState.CLOSED || state == StorageState.CLOSING) {
                return;
            }
            state = StorageState.CLOSING;
            readiness.completeExceptionally(new StorageClosedException());
            resourcesToClose = resources;
            resources = null;
        }

        for (Runnable pending : executor.shutdownNow()) {
            if (pending instanceof JdbcStorageService.TransactionTask<?> task) {
                task.fail(new StorageClosedException());
            }
        }

        Thread cleanup = new Thread(() -> {
            if (resourcesToClose != null) {
                try {
                    resourcesToClose.close();
                } catch (RuntimeException failure) {
                    logger.warning("Storage pool shutdown failed (" + failure.getClass().getSimpleName() + ").");
                }
            }
            boolean terminated;
            try {
                terminated = executor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                terminated = false;
            }
            if (!terminated) {
                logger.warning("Storage workers did not terminate before the shutdown deadline.");
            }
            state = StorageState.CLOSED;
            shutdown.complete(null);
        }, "Vaelith-Storage-Cleanup");
        cleanup.setDaemon(true);
        cleanup.start();
    }

    private void initialize() {
        DataSourceResources candidate = null;
        try {
            candidate = createDataSource();
            boolean closing;
            synchronized (lifecycleLock) {
                closing = state != StorageState.STARTING;
                if (!closing) {
                    resources = candidate;
                }
            }
            if (closing) {
                closeResourcesOnCurrentWorker(candidate);
                return;
            }

            Flyway.configure(JdbcStorageService.class.getClassLoader())
                    .dataSource(candidate.pool())
                    .locations(migrationLocations.toArray(String[]::new))
                    .failOnMissingLocations(true)
                    .validateOnMigrate(true)
                    .baselineOnMigrate(false)
                    .outOfOrder(false)
                    .cleanDisabled(true)
                    .load()
                    .migrate();

            synchronized (lifecycleLock) {
                if (state != StorageState.STARTING) {
                    return;
                }
                state = StorageState.READY;
                readiness.complete(null);
            }
        } catch (Throwable failure) {
            if (candidate != null) {
                synchronized (lifecycleLock) {
                    if (resources == candidate) {
                        resources = null;
                    }
                }
                closeResourcesOnCurrentWorker(candidate);
            }
            failInitialization(failure);
            if (failure instanceof Error error) {
                throw error;
            }
        }
    }

    private DataSourceResources createDataSource() throws Exception {
        HikariConfig pool = new HikariConfig();
        pool.setPoolName("Vaelith-" + configuration.provider().name());
        pool.setMaximumPoolSize(configuration.effectiveWorkerThreads());
        pool.setMinimumIdle(1);
        pool.setConnectionTimeout(configuration.postgresConnectionTimeoutMillis());
        pool.setValidationTimeout(250);
        pool.setInitializationFailTimeout(configuration.postgresConnectionTimeoutMillis());
        pool.setAutoCommit(true);
        pool.setRegisterMbeans(false);
        SqliteDataSourceHandle sqliteDataSource = null;

        if (configuration.provider() == StorageProvider.SQLITE) {
            Path databaseFile = dataDirectory.resolve(configuration.sqliteFile()).normalize();
            if (!databaseFile.startsWith(dataDirectory)) {
                throw new StorageConfigurationException(
                        "storage.sqlite.file must stay inside the Vaelith data directory"
                );
            }
            Path parent = databaseFile.getParent();
            if (parent == null) {
                throw new StorageConfigurationException("storage.sqlite.file must name a database file");
            }
            Files.createDirectories(parent);
            String path = databaseFile.toAbsolutePath().toString().replace('\\', '/');
            String jdbcUrl = "jdbc:sqlite:" + path
                    + "?journal_mode=WAL&busy_timeout=" + configuration.sqliteBusyTimeoutMillis()
                    + "&foreign_keys=true";
            URL codeSource = JdbcStorageService.class.getProtectionDomain().getCodeSource().getLocation();
            sqliteDataSource = SqliteDataSourceHandle.create(codeSource, jdbcUrl);
            if (sqliteDataSource == null) {
                pool.setDriverClassName("org.sqlite.JDBC");
                pool.setJdbcUrl(jdbcUrl);
            } else {
                pool.setDataSource(sqliteDataSource.dataSource());
            }
        } else {
            String password = environment.get(configuration.postgresPasswordEnvironmentVariable());
            if (password == null || password.isBlank()) {
                throw new StorageConfigurationException(
                        "Required PostgreSQL password environment variable is not set: "
                                + configuration.postgresPasswordEnvironmentVariable()
                );
            }
            pool.setDriverClassName("org.postgresql.Driver");
            pool.setJdbcUrl(configuration.postgresJdbcUrl());
            pool.setUsername(configuration.postgresUsername());
            pool.setPassword(password);
            pool.addDataSourceProperty("sslmode", configuration.postgresSslMode().driverValue());
            pool.addDataSourceProperty(
                    "connectTimeout",
                    timeoutSeconds(configuration.postgresConnectionTimeoutMillis())
            );
            pool.addDataSourceProperty(
                    "socketTimeout",
                    timeoutSeconds(configuration.postgresSocketTimeoutMillis())
            );
        }
        try {
            return new DataSourceResources(new HikariDataSource(pool), sqliteDataSource);
        } catch (RuntimeException | Error failure) {
            closeSqliteDataSourceOnCurrentWorker(sqliteDataSource);
            throw failure;
        }
    }

    private void failInitialization(Throwable failure) {
        synchronized (lifecycleLock) {
            if (state == StorageState.STARTING) {
                state = StorageState.FAILED;
                readiness.completeExceptionally(new StorageException("Storage initialization failed", failure));
            }
        }
    }

    private void closeResourcesOnCurrentWorker(DataSourceResources resources) {
        try {
            resources.close();
        } catch (RuntimeException failure) {
            logger.warning("Storage resource cleanup failed (" + failure.getClass().getSimpleName() + ").");
        }
    }

    private void closeSqliteDataSourceOnCurrentWorker(SqliteDataSourceHandle sqliteDataSource) {
        if (sqliteDataSource == null) {
            return;
        }
        try {
            sqliteDataSource.close();
        } catch (Exception failure) {
            logger.warning("SQLite class loader cleanup failed (" + failure.getClass().getSimpleName() + ").");
        }
    }

    private static int timeoutSeconds(int milliseconds) {
        return Math.max(1, (milliseconds + 999) / 1_000);
    }

    private final class TransactionTask<T> implements Runnable {
        private final StorageScope scope;
        private final TransactionWork<T> work;
        private final CompletableFuture<T> result = new CompletableFuture<>();

        private TransactionTask(StorageScope scope, TransactionWork<T> work) {
            this.scope = scope;
            this.work = work;
        }

        @Override
        public void run() {
            try {
                readiness.join();
                if (state != StorageState.READY) {
                    throw new StorageClosedException();
                }
                DataSourceResources currentResources = resources;
                if (currentResources == null) {
                    throw new StorageException("Storage pool is unavailable");
                }
                result.complete(executeTransaction(currentResources.pool()));
            } catch (CompletionException failedInitialization) {
                result.completeExceptionally(failedInitialization.getCause());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
                if (failure instanceof Error error) {
                    throw error;
                }
            }
        }

        private T executeTransaction(HikariDataSource pool) throws Exception {
            try (Connection connection = pool.getConnection()) {
                connection.setAutoCommit(false);
                StorageTransaction transaction = new StorageTransaction(connection, scope);
                IN_TRANSACTION.set(true);
                try {
                    T value = work.execute(transaction);
                    connection.commit();
                    return value;
                } catch (Throwable workFailure) {
                    try {
                        connection.rollback();
                    } catch (SQLException rollbackFailure) {
                        workFailure.addSuppressed(rollbackFailure);
                    }
                    if (workFailure instanceof Exception exception) {
                        throw exception;
                    }
                    if (workFailure instanceof Error error) {
                        throw error;
                    }
                    throw new StorageException("Transaction failed", workFailure);
                } finally {
                    transaction.finish();
                    IN_TRANSACTION.remove();
                }
            }
        }

        private void fail(Throwable failure) {
            result.completeExceptionally(failure);
        }
    }

    private static final class DataSourceResources {
        private final HikariDataSource pool;
        private final SqliteDataSourceHandle sqliteDataSource;

        private DataSourceResources(HikariDataSource pool, SqliteDataSourceHandle sqliteDataSource) {
            this.pool = pool;
            this.sqliteDataSource = sqliteDataSource;
        }

        private HikariDataSource pool() {
            return pool;
        }

        private void close() {
            RuntimeException closeFailure = null;
            try {
                pool.close();
            } catch (RuntimeException failure) {
                closeFailure = failure;
            }
            if (sqliteDataSource != null) {
                try {
                    sqliteDataSource.close();
                } catch (Exception failure) {
                    if (closeFailure == null) {
                        closeFailure = new StorageException("SQLite class loader cleanup failed", failure);
                    } else {
                        closeFailure.addSuppressed(failure);
                    }
                }
            }
            if (closeFailure != null) {
                throw closeFailure;
            }
        }
    }

    private static final class StorageThreadFactory implements ThreadFactory {
        private final AtomicInteger threadNumber = new AtomicInteger();

        @Override
        public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "Vaelith-Storage-" + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
