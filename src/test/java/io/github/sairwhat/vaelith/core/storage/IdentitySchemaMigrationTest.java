package io.github.sairwhat.vaelith.core.storage;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class IdentitySchemaMigrationTest {
    private static final String POSTGRES_IMAGE = "postgres:18.7-alpine3.23";
    private static final String POSTGRES_PASSWORD = "identity-migration-test-password";
    private static final String SCOPE = "GLOBAL";
    private static final String TENANT = "tenant-a";
    private static final String NETWORK = "network-a";
    private static final String SCOPE_ID = "global";
    private static final long OBSERVED_AT = 1_800_000_000_000_000L;

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(POSTGRES_IMAGE)
            .withDatabaseName("vaelith_identity_migration")
            .withUsername("vaelith")
            .withPassword(POSTGRES_PASSWORD);

    @TempDir
    Path temporaryDirectory;

    @Test
    void v1IdentityRowsArePreservedAndClassifiedWithoutPromotingLegacyProxyMappings() throws Exception {
        verifySqlite(temporaryDirectory.resolve("identity-v1.db"));
        verifyPostgresql();
    }

    private static void verifySqlite(Path file) throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + file.toAbsolutePath();
        verifyUpgrade(jdbcUrl, null, null);
    }

    private static void verifyPostgresql() throws Exception {
        String schema = "phase4b1_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(),
                POSTGRES_PASSWORD
        ); Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
        String jdbcUrl = POSTGRES.getJdbcUrl() + "?currentSchema=" + schema;
        try {
            verifyUpgrade(jdbcUrl, POSTGRES.getUsername(), POSTGRES_PASSWORD);
        } finally {
            try (Connection connection = DriverManager.getConnection(
                    POSTGRES.getJdbcUrl(),
                    POSTGRES.getUsername(),
                    POSTGRES_PASSWORD
            ); Statement statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static void verifyUpgrade(String jdbcUrl, String username, String password) throws Exception {
        Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("1"))
                .load()
                .migrate();
        UUID premiumExternalId = UUID.fromString("20000000-0000-0000-0000-000000000001");
        UUID offlineExternalId = UUID.fromString("20000000-0000-0000-0000-000000000002");
        UUID proxyExternalId = UUID.fromString("20000000-0000-0000-0000-000000000003");
        UUID premiumProfileId = UUID.fromString("30000000-0000-0000-0000-000000000001");
        UUID offlineProfileId = UUID.fromString("30000000-0000-0000-0000-000000000002");
        UUID proxyProfileId = UUID.fromString("30000000-0000-0000-0000-000000000003");
        try (Connection connection = DriverManager.getConnection(jdbcUrl, username, password)) {
            insertLegacyIdentity(
                    connection,
                    premiumProfileId,
                    premiumExternalId,
                    "Premium",
                    "MOJANG",
                    "PAPER_ONLINE_MODE_AUTHENTICATED",
                    1
            );
            insertLegacyIdentity(
                    connection,
                    offlineProfileId,
                    offlineExternalId,
                    "Offline",
                    "OFFLINE",
                    "OFFLINE_PROFILE_UNVERIFIED",
                    0
            );
            insertLegacyIdentity(
                    connection,
                    proxyProfileId,
                    proxyExternalId,
                    "Proxy",
                    "TRUSTED_PROXY",
                    "TRUSTED_PROXY_VERIFIED",
                    1
            );
            insertLegacyHistoryAndPreference(connection, premiumProfileId);
        }

        Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(jdbcUrl, username, password)) {
            assertEquals(3, count(connection, "vaelith_player_profiles"));
            assertEquals(3, count(connection, "vaelith_player_identities"));
            assertEquals(2, count(connection, "vaelith_player_identity_evidence"));
            assertEquals(1, count(connection, "vaelith_player_username_history"));
            assertEquals(1, count(connection, "vaelith_player_preferences"));
            assertProfileUnchanged(connection, premiumProfileId, "Premium");
            assertHistoryAndPreferenceUnchanged(connection, premiumProfileId);
            assertMigratedIdentity(
                    connection,
                    "MOJANG",
                    premiumExternalId,
                    premiumProfileId,
                    "MOJANG_SESSION",
                    "NATIVE_SERVER",
                    1
            );
            assertMigratedIdentity(
                    connection,
                    "OFFLINE",
                    offlineExternalId,
                    offlineProfileId,
                    "NONE",
                    "UNVERIFIED_OFFLINE",
                    0
            );
            assertLegacyProxyUnchanged(
                    connection,
                    proxyExternalId,
                    proxyProfileId
            );
            assertNotEquals(premiumProfileId, proxyProfileId);
        }
    }

    private static void insertLegacyIdentity(
            Connection connection,
            UUID playerId,
            UUID externalId,
            String username,
            String provider,
            String provenance,
            int verified
    ) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO vaelith_player_profiles
                    (scope_type, tenant_id, network_id, scope_id, player_id,
                     current_username, first_seen_at, last_seen_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, playerId.toString());
            statement.setString(6, username);
            statement.setLong(7, OBSERVED_AT);
            statement.setLong(8, OBSERVED_AT);
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO vaelith_player_identities
                    (scope_type, tenant_id, network_id, scope_id, identity_provider, external_id,
                     verification_provenance, verified, player_id, first_seen_at, last_seen_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, provider);
            statement.setString(6, externalId.toString());
            statement.setString(7, provenance);
            statement.setInt(8, verified);
            statement.setString(9, playerId.toString());
            statement.setLong(10, OBSERVED_AT);
            statement.setLong(11, OBSERVED_AT);
            statement.executeUpdate();
        }
    }

    private static void insertLegacyHistoryAndPreference(Connection connection, UUID playerId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO vaelith_player_username_history
                    (scope_type, tenant_id, network_id, scope_id, observation_id, player_id, username, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, "40000000-0000-0000-0000-000000000001");
            statement.setString(6, playerId.toString());
            statement.setString(7, "PremiumOld");
            statement.setLong(8, OBSERVED_AT);
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO vaelith_player_preferences
                    (scope_type, tenant_id, network_id, scope_id, player_id,
                     preference_key, preference_value, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, playerId.toString());
            statement.setString(6, "ui.locale");
            statement.setString(7, "en-US");
            statement.setLong(8, OBSERVED_AT);
            statement.executeUpdate();
        }
    }

    private static void assertProfileUnchanged(Connection connection, UUID playerId, String expectedUsername)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT current_username, first_seen_at, last_seen_at
                FROM vaelith_player_profiles
                WHERE scope_type = ? AND tenant_id = ? AND network_id = ? AND scope_id = ? AND player_id = ?
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, playerId.toString());
            try (ResultSet results = statement.executeQuery()) {
                assertTrue(results.next(), "Existing profile remains present");
                assertEquals(expectedUsername, results.getString("current_username"));
                assertEquals(OBSERVED_AT, results.getLong("first_seen_at"));
                assertEquals(OBSERVED_AT, results.getLong("last_seen_at"));
                assertTrue(!results.next());
            }
        }
    }

    private static void assertHistoryAndPreferenceUnchanged(Connection connection, UUID playerId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT username, observed_at
                FROM vaelith_player_username_history
                WHERE scope_type = ? AND tenant_id = ? AND network_id = ? AND scope_id = ? AND player_id = ?
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, playerId.toString());
            try (ResultSet results = statement.executeQuery()) {
                assertTrue(results.next(), "Existing username history remains present");
                assertEquals("PremiumOld", results.getString("username"));
                assertEquals(OBSERVED_AT, results.getLong("observed_at"));
                assertTrue(!results.next());
            }
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT preference_value, updated_at
                FROM vaelith_player_preferences
                WHERE scope_type = ? AND tenant_id = ? AND network_id = ? AND scope_id = ?
                  AND player_id = ? AND preference_key = 'ui.locale'
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, playerId.toString());
            try (ResultSet results = statement.executeQuery()) {
                assertTrue(results.next(), "Existing preference remains present");
                assertEquals("en-US", results.getString("preference_value"));
                assertEquals(OBSERVED_AT, results.getLong("updated_at"));
                assertTrue(!results.next());
            }
        }
    }

    private static void assertMigratedIdentity(
            Connection connection,
            String provider,
            UUID externalId,
            UUID expectedPlayerId,
            String expectedMethod,
            String expectedSource,
            int expectedVerified
    ) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT player_id, authentication_method, assurance_source, verified,
                       first_seen_at, last_seen_at
                FROM vaelith_player_identity_evidence
                WHERE scope_type = ? AND tenant_id = ? AND network_id = ? AND scope_id = ?
                  AND identity_provider = ? AND external_id = ?
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, provider);
            statement.setString(6, externalId.toString());
            try (ResultSet results = statement.executeQuery()) {
                assertTrue(results.next(), "Expected the legacy identity row to survive V2");
                assertEquals(expectedPlayerId.toString(), results.getString("player_id"));
                assertEquals(expectedMethod, results.getString("authentication_method"));
                assertEquals(expectedSource, results.getString("assurance_source"));
                assertEquals(expectedVerified, results.getInt("verified"));
                assertEquals(OBSERVED_AT, results.getLong("first_seen_at"));
                assertEquals(OBSERVED_AT, results.getLong("last_seen_at"));
                assertTrue(!results.next(), "Identity key remains unique after migration");
            }
        }
    }

    private static void assertLegacyProxyUnchanged(
            Connection connection,
            UUID externalId,
            UUID expectedPlayerId
    ) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT player_id, verification_provenance, verified, first_seen_at, last_seen_at
                FROM vaelith_player_identities
                WHERE scope_type = ? AND tenant_id = ? AND network_id = ? AND scope_id = ?
                  AND identity_provider = 'TRUSTED_PROXY' AND external_id = ?
                """)) {
            statement.setString(1, SCOPE);
            statement.setString(2, TENANT);
            statement.setString(3, NETWORK);
            statement.setString(4, SCOPE_ID);
            statement.setString(5, externalId.toString());
            try (ResultSet results = statement.executeQuery()) {
                assertTrue(results.next(), "Legacy proxy identity remains in its original table");
                assertEquals(expectedPlayerId.toString(), results.getString("player_id"));
                assertEquals("TRUSTED_PROXY_VERIFIED", results.getString("verification_provenance"));
                assertEquals(1, results.getInt("verified"));
                assertEquals(OBSERVED_AT, results.getLong("first_seen_at"));
                assertEquals(OBSERVED_AT, results.getLong("last_seen_at"));
                assertTrue(!results.next());
            }
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*)
                FROM vaelith_player_identity_evidence
                WHERE identity_provider = 'TRUSTED_PROXY' AND external_id = ?
                """)) {
            statement.setString(1, externalId.toString());
            try (ResultSet results = statement.executeQuery()) {
                results.next();
                assertEquals(0, results.getInt(1), "Legacy proxy mappings are never auto-promoted");
            }
        }
    }

    private static int count(Connection connection, String table) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet results = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            results.next();
            return results.getInt(1);
        }
    }
}
