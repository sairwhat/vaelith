package io.github.sairwhat.vaelith.core.identity;

import io.github.sairwhat.vaelith.core.storage.StorageScope;
import io.github.sairwhat.vaelith.core.storage.StorageConfiguration;
import io.github.sairwhat.vaelith.core.storage.StorageProvider;
import io.github.sairwhat.vaelith.core.storage.StorageService;
import io.github.sairwhat.vaelith.core.storage.StorageServiceFactory;
import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class PlayerIdentityIntegrationTest {
    private static final String POSTGRES_IMAGE = "postgres:18.7-alpine3.23";
    private static final String POSTGRES_PASSWORD = "identity-test-container-password";
    private static final StorageScope PRIMARY_SCOPE = StorageScope.global("tenant-a", "network-a");

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(POSTGRES_IMAGE)
            .withDatabaseName("vaelith_identity")
            .withUsername("vaelith")
            .withPassword(POSTGRES_PASSWORD);

    @TempDir
    Path temporaryDirectory;

    @Test
    void identityProfilesAndSessionsPersistAndRemainIsolatedInSqliteAndPostgresql() throws Exception {
        verifyProvider("sqlite", dataDirectory ->
                startSqlite(dataDirectory), 1);
        verifyProvider("postgresql", dataDirectory ->
                startPostgresql(
                        dataDirectory,
                        POSTGRES.getJdbcUrl().split("\\?", 2)[0],
                        POSTGRES.getUsername(),
                        POSTGRES_PASSWORD,
                        4,
                        128
                ), 4);
    }

    private void verifyProvider(String name, StorageStarter starter, int workerCount) throws Exception {
        Path dataDirectory = temporaryDirectory.resolve(name);
        StorageService storage = starter.start(dataDirectory);
        awaitReady(storage);
        PlayerIdentityConfiguration primaryConfiguration = new PlayerIdentityConfiguration(
                PRIMARY_SCOPE,
                16,
                3
        );
        PlayerIdentityService identities = new PlayerIdentityServiceImpl(
                storage,
                primaryConfiguration,
                Clock.systemUTC()
        );
        VaelithPlayerId premiumPlayerId;
        UUID premiumExternalId = UUID.randomUUID();
        IdentityEvidence premiumEvidence = IdentityEvidence.fromPaperSession(premiumExternalId, true);

        try {
            PlayerSession first = await(identities.openSession(
                    premiumExternalId,
                    premiumEvidence,
                    "Alex"
            ));
            premiumPlayerId = first.playerId();
            assertTrue(first.profileCreated());
            assertTrue(first.verified());
            assertNotEquals(premiumExternalId, premiumPlayerId.value());
            assertEquals("Alex", first.profile().currentUsername());
            assertTrue(identities.isCurrent(first));
            assertEquals(Optional.of(first), identities.onlineSession(premiumExternalId));
            assertEquals(first, identities.onlineSession(premiumPlayerId).orElseThrow());

            List<PlayerIdentityMapping> premiumMappings = await(identities.identityMappings(premiumPlayerId));
            assertEquals(1, premiumMappings.size());
            assertEquals(IdentityProvider.MOJANG, premiumMappings.getFirst().provider());
            assertEquals(AuthenticationMethod.MOJANG_SESSION,
                    premiumMappings.getFirst().authenticationMethod());
            assertEquals(AssuranceSource.NATIVE_SERVER, premiumMappings.getFirst().assuranceSource());
            assertTrue(premiumMappings.getFirst().verified());
            assertEquals(premiumExternalId, premiumMappings.getFirst().externalId());

            assertEquals(Optional.of(first), identities.disconnect(first));
            PlayerSession existing = await(identities.openSession(
                    premiumExternalId,
                    premiumEvidence,
                    "Alex"
            ));
            assertFalse(existing.profileCreated());
            assertEquals(premiumPlayerId, existing.playerId());
            assertTrue(identities.disconnect(premiumExternalId).isPresent());

            PlayerSession renamed = await(identities.openSession(
                    premiumExternalId,
                    premiumEvidence,
                    "Alexis"
            ));
            assertEquals(premiumPlayerId, renamed.playerId());
            assertEquals(Optional.of("Alex"), renamed.previousUsername());
            assertEquals("Alexis", renamed.profile().currentUsername());
            List<UsernameHistoryEntry> history = await(identities.usernameHistory(premiumPlayerId, 10));
            assertEquals(List.of("Alexis", "Alex"), history.stream().map(UsernameHistoryEntry::username).toList());
            assertEquals(1, await(identities.usernameHistory(premiumPlayerId, 1)).size());
            assertTrue(identities.disconnect(renamed).isPresent());

            UUID proxyConnectionId = UUID.randomUUID();
            IdentityEvidence proxyEvidence = VerifiedLoginEvidence.trustedVelocityMojangSession(
                    proxyConnectionId,
                    premiumExternalId
            ).identityEvidence();
            PlayerSession proxyAuthenticated = await(identities.openSession(
                    proxyConnectionId,
                    proxyEvidence,
                    "Alexis"
            ));
            assertEquals(premiumPlayerId, proxyAuthenticated.playerId());
            assertEquals(IdentityProvider.MOJANG, proxyAuthenticated.provider());
            assertEquals(AuthenticationMethod.MOJANG_SESSION, proxyAuthenticated.authenticationMethod());
            assertEquals(AssuranceSource.TRUSTED_VELOCITY, proxyAuthenticated.assuranceSource());
            PlayerIdentityMapping updatedPremiumMapping =
                    await(identities.identityMappings(premiumPlayerId)).getFirst();
            assertEquals(AssuranceSource.TRUSTED_VELOCITY, updatedPremiumMapping.assuranceSource());
            assertTrue(identities.disconnect(proxyAuthenticated).isPresent());

            PlayerSession sameNameDifferentIdentity = await(identities.openSession(
                    UUID.randomUUID(),
                    IdentityEvidence.fromPaperSession(UUID.randomUUID(), true),
                    "Alexis"
            ));
            assertNotEquals(premiumPlayerId, sameNameDifferentIdentity.playerId());
            assertTrue(identities.disconnect(sameNameDifferentIdentity).isPresent());

            PlayerSession offline = await(identities.openSession(
                    premiumExternalId,
                    IdentityEvidence.fromPaperSession(premiumExternalId, false),
                    "Alexis"
            ));
            assertNotEquals(premiumPlayerId, offline.playerId());
            assertEquals(IdentityProvider.OFFLINE, offline.provider());
            assertEquals(AuthenticationMethod.NONE, offline.authenticationMethod());
            assertEquals(AssuranceSource.UNVERIFIED_OFFLINE, offline.assuranceSource());
            assertFalse(offline.verified());
            assertEquals(Optional.of(offline.profile()), await(identities.findOfflineProfile(premiumExternalId)));
            assertEquals(Optional.empty(), await(identities.findByIdentity(
                    IdentityProvider.TRUSTED_PROXY,
                    premiumExternalId
            )));
            assertTrue(identities.disconnect(offline).isPresent());

            VaelithPlayerId legacyProxyPlayerId = new VaelithPlayerId(UUID.randomUUID());
            await(insertLegacyProxyMapping(storage, PRIMARY_SCOPE, legacyProxyPlayerId, premiumExternalId));
            assertEquals(
                    Optional.of(legacyProxyPlayerId),
                    await(identities.findByIdentity(IdentityProvider.TRUSTED_PROXY, premiumExternalId))
                            .map(PlayerProfile::id)
            );
            PlayerIdentityMapping legacyProxyMapping =
                    await(identities.identityMappings(legacyProxyPlayerId)).getFirst();
            assertEquals(IdentityProvider.TRUSTED_PROXY, legacyProxyMapping.provider());
            assertEquals(AssuranceSource.LEGACY_TRUSTED_PROXY, legacyProxyMapping.assuranceSource());
            assertFalse(legacyProxyMapping.verified());
            assertNotEquals(premiumPlayerId, legacyProxyPlayerId);

            await(identities.setPreference(premiumPlayerId, "ui.locale", "en-US"));
            assertEquals(Optional.of("en-US"), await(identities.preference(premiumPlayerId, "ui.locale")));
            long laterPreferenceTimestamp = JdbcPlayerIdentityRepository.toEpochMicros(
                    java.time.Instant.now()
            ) + 1_000_000;
            JdbcPlayerIdentityRepository repository = new JdbcPlayerIdentityRepository();
            await(storage.transaction(PRIMARY_SCOPE, transaction -> {
                repository.setPreference(
                        transaction,
                        premiumPlayerId,
                        "test.stale-write",
                        "newer",
                        laterPreferenceTimestamp
                );
                return null;
            }));
            await(storage.transaction(PRIMARY_SCOPE, transaction -> {
                repository.setPreference(
                        transaction,
                        premiumPlayerId,
                        "test.stale-write",
                        "older",
                        laterPreferenceTimestamp - 1
                );
                return null;
            }));
            assertEquals(Optional.of("newer"), await(identities.preference(premiumPlayerId, "test.stale-write")));
            await(identities.setPreference(premiumPlayerId, "chat.enabled", "false"));
            assertEquals(Optional.of("false"), await(identities.preference(premiumPlayerId, "chat.enabled")));
            await(identities.removePreference(premiumPlayerId, "chat.enabled"));
            assertEquals(Optional.empty(), await(identities.preference(premiumPlayerId, "chat.enabled")));
            assertThrows(IllegalArgumentException.class,
                    () -> identities.setPreference(premiumPlayerId, "Bad Key", "value"));
            assertThrows(IllegalArgumentException.class,
                    () -> identities.setPreference(premiumPlayerId, "ui.locale", "x".repeat(1_025)));

            PlayerIdentityService otherTenant = new PlayerIdentityServiceImpl(
                    storage,
                    new PlayerIdentityConfiguration(StorageScope.global("tenant-b", "network-a"), 16, 3),
                    Clock.systemUTC()
            );
            try {
                PlayerSession tenantProfile = await(otherTenant.openSession(
                        premiumExternalId,
                        premiumEvidence,
                        "Alexis"
                ));
                assertNotEquals(premiumPlayerId, tenantProfile.playerId());
                assertEquals(Optional.empty(), await(identities.findById(tenantProfile.playerId())));
                assertTrue(otherTenant.disconnect(tenantProfile).isPresent());
            } finally {
                otherTenant.close();
            }

            PlayerIdentityService otherNetwork = new PlayerIdentityServiceImpl(
                    storage,
                    new PlayerIdentityConfiguration(StorageScope.global("tenant-a", "network-b"), 16, 3),
                    Clock.systemUTC()
            );
            try {
                assertEquals(Optional.empty(), await(otherNetwork.findByIdentity(
                        IdentityProvider.MOJANG,
                        premiumExternalId
                )));
                PlayerSession networkProfile = await(otherNetwork.openSession(
                        premiumExternalId,
                        premiumEvidence,
                        "Alexis"
                ));
                assertNotEquals(premiumPlayerId, networkProfile.playerId());
                assertEquals(Optional.of(networkProfile.profile()), await(otherNetwork.findByIdentity(
                        IdentityProvider.MOJANG,
                        premiumExternalId
                )));
                assertTrue(otherNetwork.disconnect(networkProfile).isPresent());
            } finally {
                otherNetwork.close();
            }
            PlayerProfile resolvedAfterProxySession = await(identities.findByIdentity(
                    IdentityProvider.MOJANG,
                    premiumExternalId
            )).orElseThrow();
            assertEquals(renamed.playerId(), resolvedAfterProxySession.id());
            assertEquals("Alexis", resolvedAfterProxySession.currentUsername());
            assertTrue(resolvedAfterProxySession.lastSeenAt().isAfter(renamed.profile().lastSeenAt()));

            verifyConcurrentProfileCreation(storage, identities, PRIMARY_SCOPE, workerCount);
            verifyShutdownDuringLoad(storage, primaryConfiguration, PRIMARY_SCOPE, workerCount);
        } finally {
            identities.close();
            closeAndWait(storage);
        }

        StorageService restartedStorage = starter.start(dataDirectory);
        awaitReady(restartedStorage);
        PlayerIdentityService restarted = new PlayerIdentityServiceImpl(
                restartedStorage,
                primaryConfiguration,
                Clock.systemUTC()
        );
        try {
            Optional<PlayerProfile> persisted = await(restarted.findByIdentity(
                    IdentityProvider.MOJANG,
                    premiumExternalId
            ));
            assertTrue(persisted.isPresent());
            assertEquals(premiumPlayerId, persisted.get().id());
            assertEquals("Alexis", persisted.get().currentUsername());
            assertEquals(2, await(restarted.usernameHistory(premiumPlayerId, 10)).size());
            assertEquals("en-US", await(restarted.preference(premiumPlayerId, "ui.locale")).orElseThrow());
            assertEquals(1, await(restarted.identityMappings(premiumPlayerId)).size());
        } finally {
            restarted.close();
            closeAndWait(restartedStorage);
        }

        PlayerIdentityService failedService = new PlayerIdentityServiceImpl(
                restartedStorage,
                primaryConfiguration,
                Clock.systemUTC()
        );
        UUID failedPlayerId = UUID.randomUUID();
        assertThrows(Exception.class, () -> await(failedService.openSession(
                failedPlayerId,
                IdentityEvidence.fromPaperSession(failedPlayerId, true),
                "FailureCase"
        )));
        assertEquals(Optional.empty(), failedService.onlineSession(failedPlayerId));
        failedService.close();
    }

    private static void verifyConcurrentProfileCreation(
            StorageService storage,
            PlayerIdentityService identities,
            StorageScope scope,
            int workerCount
    ) throws Exception {
        CountDownLatch enteredWorkers = new CountDownLatch(workerCount);
        CountDownLatch releaseWorkers = new CountDownLatch(1);
        List<CompletionStage<Void>> blockers = new ArrayList<>();
        for (int index = 0; index < workerCount; index++) {
            blockers.add(storage.transaction(scope, transaction -> {
                transaction.connection();
                enteredWorkers.countDown();
                if (!releaseWorkers.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for identity concurrency test release");
                }
                return null;
            }));
        }
        assertTrue(enteredWorkers.await(10, TimeUnit.SECONDS), "all storage workers should be occupied");

        ExecutorService callers = Executors.newFixedThreadPool(2);
        CountDownLatch callerReady = new CountDownLatch(2);
        CountDownLatch startCalls = new CountDownLatch(1);
        UUID sharedExternalId = UUID.randomUUID();
        IdentityEvidence evidence = IdentityEvidence.fromPaperSession(sharedExternalId, true);
        UUID firstPlatformId = UUID.randomUUID();
        UUID secondPlatformId = UUID.randomUUID();
        try {
            Future<CompletionStage<PlayerSession>> firstInvocation = callers.submit(() -> {
                callerReady.countDown();
                assertTrue(startCalls.await(10, TimeUnit.SECONDS));
                return identities.openSession(firstPlatformId, evidence, "RacingName");
            });
            Future<CompletionStage<PlayerSession>> secondInvocation = callers.submit(() -> {
                callerReady.countDown();
                assertTrue(startCalls.await(10, TimeUnit.SECONDS));
                return identities.openSession(secondPlatformId, evidence, "RacingName");
            });
            assertTrue(callerReady.await(10, TimeUnit.SECONDS));
            startCalls.countDown();
            CompletionStage<PlayerSession> first = firstInvocation.get(10, TimeUnit.SECONDS);
            CompletionStage<PlayerSession> second = secondInvocation.get(10, TimeUnit.SECONDS);
            releaseWorkers.countDown();
            for (CompletionStage<Void> blocker : blockers) {
                await(blocker);
            }

            Outcome firstResult = outcome(first);
            Outcome secondResult = outcome(second);
            assertNotNull(firstResult.session() != null ? firstResult.session() : secondResult.session());
            assertTrue((firstResult.session() == null) ^ (secondResult.session() == null),
                    "only one platform session may own one identity on this server");
            Throwable rejected = firstResult.failure() == null ? secondResult.failure() : firstResult.failure();
            assertTrue(rootCause(rejected) instanceof DuplicatePlayerSessionException);
            PlayerSession winner = firstResult.session() == null ? secondResult.session() : firstResult.session();
            PlayerProfile persisted = await(identities.findByIdentity(
                    IdentityProvider.MOJANG,
                    sharedExternalId
            )).orElseThrow();
            assertEquals(winner.playerId(), persisted.id());
            assertEquals("RacingName", persisted.currentUsername());
            int mappingRows = await(storage.transaction(scope, transaction -> {
                String sql = "SELECT count(*) FROM vaelith_player_identity_evidence WHERE "
                        + transaction.scopePredicate().sql()
                        + " AND identity_provider = ? AND external_id = ?";
                try (PreparedStatement statement = transaction.connection().prepareStatement(sql)) {
                    int parameter = transaction.scopePredicate().bind(statement, 1);
                    statement.setString(parameter++, IdentityProvider.MOJANG.name());
                    statement.setString(parameter, sharedExternalId.toString());
                    try (ResultSet results = statement.executeQuery()) {
                        results.next();
                        return results.getInt(1);
                    }
                }
            }));
            assertEquals(1, mappingRows);
            identities.disconnect(winner);
        } finally {
            releaseWorkers.countDown();
            callers.shutdownNow();
            assertTrue(callers.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private static CompletionStage<Void> insertLegacyProxyMapping(
            StorageService storage,
            StorageScope scope,
            VaelithPlayerId playerId,
            UUID externalId
    ) {
        long observedAt = JdbcPlayerIdentityRepository.toEpochMicros(java.time.Instant.now());
        return storage.transaction(scope, transaction -> {
            try (PreparedStatement profile = transaction.connection().prepareStatement("""
                    INSERT INTO vaelith_player_profiles
                        (scope_type, tenant_id, network_id, scope_id, player_id,
                         current_username, first_seen_at, last_seen_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                int parameter = transaction.scopePredicate().bind(profile, 1);
                profile.setString(parameter++, playerId.value().toString());
                profile.setString(parameter++, "LegacyProxy");
                profile.setLong(parameter++, observedAt);
                profile.setLong(parameter, observedAt);
                profile.executeUpdate();
            }
            try (PreparedStatement identity = transaction.connection().prepareStatement("""
                    INSERT INTO vaelith_player_identities
                        (scope_type, tenant_id, network_id, scope_id, identity_provider, external_id,
                         verification_provenance, verified, player_id, first_seen_at, last_seen_at)
                    VALUES (?, ?, ?, ?, 'TRUSTED_PROXY', ?, 'TRUSTED_PROXY_VERIFIED', 1, ?, ?, ?)
                    """)) {
                int parameter = transaction.scopePredicate().bind(identity, 1);
                identity.setString(parameter++, externalId.toString());
                identity.setString(parameter++, playerId.value().toString());
                identity.setLong(parameter++, observedAt);
                identity.setLong(parameter, observedAt);
                identity.executeUpdate();
            }
            return null;
        });
    }

    private static void verifyShutdownDuringLoad(
            StorageService storage,
            PlayerIdentityConfiguration configuration,
            StorageScope scope,
            int workerCount
    ) throws Exception {
        CountDownLatch enteredWorkers = new CountDownLatch(workerCount);
        CountDownLatch releaseWorkers = new CountDownLatch(1);
        List<CompletionStage<Void>> blockers = new ArrayList<>();
        for (int index = 0; index < workerCount; index++) {
            blockers.add(storage.transaction(scope, transaction -> {
                transaction.connection();
                enteredWorkers.countDown();
                if (!releaseWorkers.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for identity shutdown test release");
                }
                return null;
            }));
        }
        assertTrue(enteredWorkers.await(10, TimeUnit.SECONDS));
        PlayerIdentityService identities = new PlayerIdentityServiceImpl(storage, configuration, Clock.systemUTC());
        UUID platformId = UUID.randomUUID();
        CompletionStage<PlayerSession> loading = identities.openSession(
                platformId,
                IdentityEvidence.fromPaperSession(platformId, false),
                "ShutdownCase"
        );
        identities.close();
        assertThrows(Exception.class, () -> await(loading));
        assertEquals(Optional.empty(), identities.onlineSession(platformId));
        storage.close();
        releaseWorkers.countDown();
        for (CompletionStage<Void> blocker : blockers) {
            blocker.handle((ignored, failure) -> null).toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
        storage.shutdownComplete().toCompletableFuture().get(10, TimeUnit.SECONDS);
    }

    private static Outcome outcome(CompletionStage<PlayerSession> stage) throws Exception {
        try {
            return new Outcome(stage.toCompletableFuture().get(30, TimeUnit.SECONDS), null);
        } catch (ExecutionException failure) {
            return new Outcome(null, failure.getCause());
        }
    }

    private static StorageService startSqlite(Path dataDirectory) {
        StorageConfiguration configuration = new StorageConfiguration(
                StorageProvider.SQLITE,
                Path.of("identity.db"),
                5_000,
                1,
                128,
                "jdbc:postgresql://127.0.0.1:54329/vaelith",
                "vaelith",
                "VAELITH_TEST_POSTGRES_PASSWORD",
                StorageConfiguration.PostgresSslMode.DISABLE,
                5_000,
                30_000
        );
        return StorageServiceFactory.start(
                configuration,
                dataDirectory,
                Map.of(),
                new VaelithLogger(Logger.getLogger("VaelithPlayerIdentityTest"), "PlayerIdentityTest")
        );
    }

    private static StorageService startPostgresql(
            Path dataDirectory,
            String jdbcUrl,
            String username,
            String password,
            int workerCount,
            int queueCapacity
    ) {
        StorageConfiguration configuration = new StorageConfiguration(
                StorageProvider.POSTGRESQL,
                Path.of("identity.db"),
                5_000,
                workerCount,
                queueCapacity,
                jdbcUrl,
                username,
                "VAELITH_TEST_POSTGRES_PASSWORD",
                StorageConfiguration.PostgresSslMode.DISABLE,
                5_000,
                30_000
        );
        return StorageServiceFactory.start(
                configuration,
                dataDirectory,
                Map.of("VAELITH_TEST_POSTGRES_PASSWORD", password),
                new VaelithLogger(Logger.getLogger("VaelithPlayerIdentityTest"), "PlayerIdentityTest")
        );
    }

    private static void awaitReady(StorageService service) throws Exception {
        service.ready().toCompletableFuture().get(30, TimeUnit.SECONDS);
    }

    private static <T> T await(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get(30, TimeUnit.SECONDS);
    }

    private static void closeAndWait(StorageService service) throws Exception {
        service.close();
        service.shutdownComplete().toCompletableFuture().get(10, TimeUnit.SECONDS);
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable cause = failure;
        while (cause != null && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    @FunctionalInterface
    private interface StorageStarter {
        StorageService start(Path dataDirectory);
    }

    private record Outcome(PlayerSession session, Throwable failure) {
    }
}
