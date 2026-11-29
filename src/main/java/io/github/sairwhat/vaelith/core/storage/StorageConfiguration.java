package io.github.sairwhat.vaelith.core.storage;

import org.bukkit.configuration.ConfigurationSection;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

public record StorageConfiguration(
        StorageProvider provider,
        Path sqliteFile,
        int sqliteBusyTimeoutMillis,
        int workerThreads,
        int maxQueuedTransactions,
        String postgresJdbcUrl,
        String postgresUsername,
        String postgresPasswordEnvironmentVariable,
        PostgresSslMode postgresSslMode,
        int postgresConnectionTimeoutMillis,
        int postgresSocketTimeoutMillis
) {
    private static final int MAX_WORKERS = 32;
    private static final int MAX_QUEUE_CAPACITY = 100_000;
    private static final Pattern POSTGRES_USERNAME = Pattern.compile("[A-Za-z0-9_.-]{1,63}");
    private static final Pattern ENVIRONMENT_VARIABLE = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,127}");

    public StorageConfiguration {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(sqliteFile, "sqliteFile");
        Objects.requireNonNull(postgresSslMode, "postgresSslMode");
        sqliteFile = validateSqliteFile(sqliteFile);
        if (sqliteBusyTimeoutMillis < 100 || sqliteBusyTimeoutMillis > 120_000) {
            throw new StorageConfigurationException(
                    "storage.sqlite.busy-timeout-ms must be between 100 and 120000"
            );
        }
        if (workerThreads < 1 || workerThreads > MAX_WORKERS) {
            throw new StorageConfigurationException("storage.worker-threads must be between 1 and " + MAX_WORKERS);
        }
        if (maxQueuedTransactions < 1 || maxQueuedTransactions > MAX_QUEUE_CAPACITY) {
            throw new StorageConfigurationException(
                    "storage.max-queued-transactions must be between 1 and " + MAX_QUEUE_CAPACITY
            );
        }
        postgresJdbcUrl = validatePostgresJdbcUrl(postgresJdbcUrl);
        if (postgresSslMode == PostgresSslMode.DISABLE && !isLoopbackPostgresHost(postgresJdbcUrl)) {
            throw new StorageConfigurationException(
                    "PostgreSQL SSL may only be disabled for a loopback database host"
            );
        }
        postgresUsername = validatePostgresUsername(postgresUsername);
        postgresPasswordEnvironmentVariable = validateEnvironmentVariable(postgresPasswordEnvironmentVariable);
        if (postgresConnectionTimeoutMillis < 1_000 || postgresConnectionTimeoutMillis > 120_000) {
            throw new StorageConfigurationException(
                    "storage.postgresql.connection-timeout-ms must be between 1000 and 120000"
            );
        }
        if (postgresSocketTimeoutMillis < 1_000 || postgresSocketTimeoutMillis > 300_000) {
            throw new StorageConfigurationException(
                    "storage.postgresql.socket-timeout-ms must be between 1000 and 300000"
            );
        }
    }

    public static StorageConfiguration from(ConfigurationSection root) {
        Objects.requireNonNull(root, "root");
        ConfigurationSection storage = root.getConfigurationSection("storage");
        if (storage == null) {
            throw new StorageConfigurationException("Missing required configuration section: storage");
        }
        ConfigurationSection sqlite = requireSection(storage, "sqlite", "storage.sqlite");
        ConfigurationSection postgres = requireSection(storage, "postgresql", "storage.postgresql");
        String providerName = readString(storage, "provider", "storage.provider").toLowerCase(Locale.ROOT);
        StorageProvider provider = switch (providerName) {
            case "sqlite" -> StorageProvider.SQLITE;
            case "postgresql" -> StorageProvider.POSTGRESQL;
            default -> throw new StorageConfigurationException(
                    "storage.provider must be either 'sqlite' or 'postgresql'"
            );
        };

        String sqliteFile = readString(sqlite, "file", "storage.sqlite.file");
        Path sqlitePath;
        try {
            sqlitePath = Path.of(sqliteFile);
        } catch (RuntimeException invalidPath) {
            throw new StorageConfigurationException("storage.sqlite.file is not a valid relative path", invalidPath);
        }

        String sslMode = readString(postgres, "ssl-mode", "storage.postgresql.ssl-mode")
                .toLowerCase(Locale.ROOT);
        PostgresSslMode parsedSslMode = switch (sslMode) {
            case "disable" -> PostgresSslMode.DISABLE;
            case "verify-ca" -> PostgresSslMode.VERIFY_CA;
            case "verify-full" -> PostgresSslMode.VERIFY_FULL;
            default -> throw new StorageConfigurationException(
                    "storage.postgresql.ssl-mode must be disable, verify-ca, or verify-full"
            );
        };

        return new StorageConfiguration(
                provider,
                sqlitePath,
                readInteger(sqlite, "busy-timeout-ms", "storage.sqlite.busy-timeout-ms"),
                readInteger(storage, "worker-threads", "storage.worker-threads"),
                readInteger(storage, "max-queued-transactions", "storage.max-queued-transactions"),
                readString(postgres, "jdbc-url", "storage.postgresql.jdbc-url"),
                readString(postgres, "username", "storage.postgresql.username"),
                readString(postgres, "password-env", "storage.postgresql.password-env"),
                parsedSslMode,
                readInteger(postgres, "connection-timeout-ms", "storage.postgresql.connection-timeout-ms"),
                readInteger(postgres, "socket-timeout-ms", "storage.postgresql.socket-timeout-ms")
        );
    }

    public int effectiveWorkerThreads() {
        return provider == StorageProvider.SQLITE ? 1 : workerThreads;
    }

    private static Path validateSqliteFile(Path file) {
        Objects.requireNonNull(file, "sqliteFile");
        Path normalized = file.normalize();
        if (file.toString().isBlank()
                || file.isAbsolute()
                || normalized.startsWith("..")
                || file.toString().contains("?")
                || file.toString().contains("#")) {
            throw new StorageConfigurationException(
                    "storage.sqlite.file must be a safe relative path inside the Vaelith data directory"
            );
        }
        return normalized;
    }

    private static String validatePostgresJdbcUrl(String jdbcUrl) {
        String value = requireNonBlank(jdbcUrl, "storage.postgresql.jdbc-url");
        if (!value.startsWith("jdbc:postgresql://")) {
            throw new StorageConfigurationException(
                    "storage.postgresql.jdbc-url must use jdbc:postgresql://"
            );
        }
        try {
            URI uri = new URI(value.substring("jdbc:".length()));
            String path = uri.getRawPath();
            if (!"postgresql".equals(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getHost().isBlank()
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null
                    || path == null
                    || path.length() < 2
                    || path.indexOf('/', 1) >= 0
                    || !path.substring(1).matches("[A-Za-z0-9_.-]{1,63}")
                    || uri.getPort() == 0
                    || uri.getPort() > 65_535) {
                throw new StorageConfigurationException(
                        "storage.postgresql.jdbc-url must contain a host and database, without credentials or query parameters"
                );
            }
        } catch (URISyntaxException invalidUrl) {
            throw new StorageConfigurationException(
                    "storage.postgresql.jdbc-url is not a valid PostgreSQL JDBC URL",
                    invalidUrl
            );
        }
        return value;
    }

    private static boolean isLoopbackPostgresHost(String jdbcUrl) {
        try {
            String host = new URI(jdbcUrl.substring("jdbc:".length())).getHost();
            if (host == null) {
                return false;
            }
            String normalizedHost = host.toLowerCase(Locale.ROOT);
            if (normalizedHost.startsWith("[") && normalizedHost.endsWith("]")) {
                normalizedHost = normalizedHost.substring(1, normalizedHost.length() - 1);
            }
            return normalizedHost.equals("localhost")
                    || normalizedHost.equals("127.0.0.1")
                    || normalizedHost.equals("::1");
        } catch (URISyntaxException invalidUrl) {
            return false;
        }
    }

    private static String validatePostgresUsername(String username) {
        String value = requireNonBlank(username, "storage.postgresql.username");
        if (!POSTGRES_USERNAME.matcher(value).matches()) {
            throw new StorageConfigurationException(
                    "storage.postgresql.username must be 1-63 ASCII letters, digits, dots, underscores, or hyphens"
            );
        }
        return value;
    }

    private static String validateEnvironmentVariable(String variable) {
        String value = requireNonBlank(variable, "storage.postgresql.password-env");
        if (!ENVIRONMENT_VARIABLE.matcher(value).matches()) {
            throw new StorageConfigurationException(
                    "storage.postgresql.password-env must name a valid environment variable"
            );
        }
        return value;
    }

    private static ConfigurationSection requireSection(
            ConfigurationSection parent,
            String key,
            String path
    ) {
        ConfigurationSection section = parent.getConfigurationSection(key);
        if (section == null) {
            throw new StorageConfigurationException("Missing required configuration section: " + path);
        }
        return section;
    }

    private static String readString(ConfigurationSection section, String key, String path) {
        Object raw = section.get(key);
        if (!(raw instanceof String value)) {
            throw new StorageConfigurationException(path + " must be a string");
        }
        return requireNonBlank(value, path);
    }

    private static String requireNonBlank(String value, String path) {
        if (value == null || value.isBlank() || !value.equals(value.trim())) {
            throw new StorageConfigurationException(path + " must not be blank or padded with whitespace");
        }
        return value;
    }

    private static int readInteger(ConfigurationSection section, String key, String path) {
        Object raw = section.get(key);
        if (!(raw instanceof Byte || raw instanceof Short || raw instanceof Integer || raw instanceof Long)) {
            throw new StorageConfigurationException(path + " must be an integer");
        }
        long numeric = ((Number) raw).longValue();
        if (numeric < Integer.MIN_VALUE || numeric > Integer.MAX_VALUE) {
            throw new StorageConfigurationException(path + " must be an integer");
        }
        return (int) numeric;
    }

    public enum PostgresSslMode {
        DISABLE("disable"),
        VERIFY_CA("verify-ca"),
        VERIFY_FULL("verify-full");

        private final String driverValue;

        PostgresSslMode(String driverValue) {
            this.driverValue = driverValue;
        }

        String driverValue() {
            return driverValue;
        }
    }
}
