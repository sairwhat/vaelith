package io.github.sairwhat.vaelith.core.storage;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageConfigurationTest {
    @Test
    void readsDefaultProviderAndBoundedStorageSettings() {
        StorageConfiguration configuration = StorageConfiguration.from(validConfiguration());

        assertEquals(StorageProvider.SQLITE, configuration.provider());
        assertEquals(Path.of("vaelith.db"), configuration.sqliteFile());
        assertEquals(1, configuration.effectiveWorkerThreads());
        assertEquals(4, configuration.workerThreads());
        assertEquals(256, configuration.maxQueuedTransactions());
        assertEquals(StorageConfiguration.PostgresSslMode.VERIFY_FULL, configuration.postgresSslMode());
    }

    @Test
    void validatesRequiredSectionsTypesRangesAndProviderNames() {
        assertThrows(StorageConfigurationException.class,
                () -> StorageConfiguration.from(new YamlConfiguration()));

        YamlConfiguration invalidProvider = validConfiguration();
        invalidProvider.set("storage.provider", "mysql");
        assertThrows(StorageConfigurationException.class, () -> StorageConfiguration.from(invalidProvider));

        YamlConfiguration invalidQueue = validConfiguration();
        invalidQueue.set("storage.max-queued-transactions", 0);
        assertThrows(StorageConfigurationException.class, () -> StorageConfiguration.from(invalidQueue));

        YamlConfiguration invalidWorkerCount = validConfiguration();
        invalidWorkerCount.set("storage.worker-threads", "4");
        assertThrows(StorageConfigurationException.class, () -> StorageConfiguration.from(invalidWorkerCount));

        YamlConfiguration unsafeSqliteFile = validConfiguration();
        unsafeSqliteFile.set("storage.sqlite.file", "../outside.db");
        assertThrows(StorageConfigurationException.class, () -> StorageConfiguration.from(unsafeSqliteFile));
    }

    @Test
    void requiresPostgresqlTlsModeAndCredentialFreeBaseUrl() {
        YamlConfiguration userInfoUrl = validConfiguration();
        userInfoUrl.set("storage.provider", "postgresql");
        userInfoUrl.set("storage.postgresql.jdbc-url", "jdbc:postgresql://user:secret@localhost/vaelith");
        StorageConfigurationException userInfo = assertThrows(
                StorageConfigurationException.class,
                () -> StorageConfiguration.from(userInfoUrl)
        );
        assertFalse(userInfo.getMessage().contains("secret"));

        YamlConfiguration queryUrl = validConfiguration();
        queryUrl.set("storage.postgresql.jdbc-url", "jdbc:postgresql://localhost/vaelith?password=secret");
        StorageConfigurationException query = assertThrows(
                StorageConfigurationException.class,
                () -> StorageConfiguration.from(queryUrl)
        );
        assertFalse(query.getMessage().contains("secret"));

        YamlConfiguration weakSslMode = validConfiguration();
        weakSslMode.set("storage.postgresql.ssl-mode", "prefer");
        assertThrows(StorageConfigurationException.class, () -> StorageConfiguration.from(weakSslMode));

        YamlConfiguration insecureRemote = validConfiguration();
        insecureRemote.set("storage.provider", "postgresql");
        insecureRemote.set("storage.postgresql.jdbc-url", "jdbc:postgresql://database.example/vaelith");
        insecureRemote.set("storage.postgresql.ssl-mode", "disable");
        assertThrows(StorageConfigurationException.class, () -> StorageConfiguration.from(insecureRemote));

        YamlConfiguration unsafeSqlitePath = validConfiguration();
        unsafeSqlitePath.set("storage.sqlite.file", "database.db?foreign_keys=false");
        assertThrows(StorageConfigurationException.class, () -> StorageConfiguration.from(unsafeSqlitePath));
    }

    @Test
    void choosesConfiguredPostgresqlWorkerConcurrency() {
        YamlConfiguration postgres = validConfiguration();
        postgres.set("storage.provider", "postgresql");
        StorageConfiguration configuration = StorageConfiguration.from(postgres);

        assertEquals(4, configuration.effectiveWorkerThreads());
        assertTrue(configuration.postgresJdbcUrl().startsWith("jdbc:postgresql://"));
    }

    private static YamlConfiguration validConfiguration() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("storage.provider", "sqlite");
        yaml.set("storage.worker-threads", 4);
        yaml.set("storage.max-queued-transactions", 256);
        yaml.set("storage.sqlite.file", "vaelith.db");
        yaml.set("storage.sqlite.busy-timeout-ms", 5_000);
        yaml.set("storage.postgresql.jdbc-url", "jdbc:postgresql://127.0.0.1:54329/vaelith");
        yaml.set("storage.postgresql.username", "vaelith");
        yaml.set("storage.postgresql.password-env", "VAELITH_POSTGRES_PASSWORD");
        yaml.set("storage.postgresql.ssl-mode", "verify-full");
        yaml.set("storage.postgresql.connection-timeout-ms", 5_000);
        yaml.set("storage.postgresql.socket-timeout-ms", 30_000);
        return yaml;
    }
}
