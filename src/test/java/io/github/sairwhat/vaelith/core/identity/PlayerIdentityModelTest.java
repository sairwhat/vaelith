package io.github.sairwhat.vaelith.core.identity;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerIdentityModelTest {
    @Test
    void identityProviderMethodAndAssuranceSourceAreDistinctFacts() {
        UUID arbitraryUuid = UUID.nameUUIDFromBytes("same-id-for-both-sources".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        IdentityEvidence online = IdentityEvidence.fromPaperSession(arbitraryUuid, true);
        IdentityEvidence offline = IdentityEvidence.fromPaperSession(arbitraryUuid, false);
        UUID connectionId = UUID.randomUUID();
        VerifiedLoginEvidence velocity = VerifiedLoginEvidence.trustedVelocityMojangSession(
                connectionId,
                arbitraryUuid
        );
        IdentityEvidence proxied = velocity.identityEvidence();

        assertEquals(IdentityProvider.MOJANG, online.provider());
        assertEquals(AuthenticationMethod.MOJANG_SESSION, online.authenticationMethod());
        assertEquals(AssuranceSource.NATIVE_SERVER, online.assuranceSource());
        assertTrue(online.verified());
        assertEquals(IdentityProvider.OFFLINE, offline.provider());
        assertEquals(AuthenticationMethod.NONE, offline.authenticationMethod());
        assertEquals(AssuranceSource.UNVERIFIED_OFFLINE, offline.assuranceSource());
        assertFalse(offline.verified());
        assertNotEquals(online.provider(), offline.provider());
        assertEquals(IdentityProvider.MOJANG, proxied.provider());
        assertEquals(AuthenticationMethod.MOJANG_SESSION, proxied.authenticationMethod());
        assertEquals(AssuranceSource.TRUSTED_VELOCITY, proxied.assuranceSource());
        assertEquals(online.externalId(), proxied.externalId());
        assertEquals(connectionId, velocity.connectionId());
        assertEquals(IdentityProvider.TRUSTED_PROXY.name(), "TRUSTED_PROXY");
    }

    @Test
    void identityConfigurationValidatesNamespaceAndResourceBounds() {
        YamlConfiguration root = new YamlConfiguration();
        root.set("identity.tenant-id", "tenant-a");
        root.set("identity.network-id", "network-a");
        root.set("identity.max-online-sessions", 40);
        root.set("identity.max-cached-profiles", 64);

        PlayerIdentityConfiguration configuration = PlayerIdentityConfiguration.from(root);
        assertEquals("tenant-a", configuration.profileScope().tenantId());
        assertEquals("network-a", configuration.profileScope().networkId());
        assertEquals(40, configuration.maximumOnlineSessions());
        assertEquals(64, configuration.maximumCachedProfiles());

        root.set("identity.network-id", "bad network id");
        assertThrows(IllegalArgumentException.class, () -> PlayerIdentityConfiguration.from(root));
        assertThrows(IllegalArgumentException.class,
                () -> new PlayerIdentityConfiguration(configuration.profileScope(), 0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new PlayerIdentityConfiguration(configuration.profileScope(), 1, 100_001));
    }

    @Test
    void identityConfigurationReadsDefaultsWithoutOverridingExplicitNamespaceValues() {
        YamlConfiguration defaults = new YamlConfiguration();
        defaults.set("identity.tenant-id", "standalone");
        defaults.set("identity.network-id", "standalone");
        defaults.set("identity.max-online-sessions", 512);
        defaults.set("identity.max-cached-profiles", 512);
        YamlConfiguration root = new YamlConfiguration();
        root.setDefaults(defaults);
        root.options().copyDefaults(true);

        PlayerIdentityConfiguration defaultConfiguration = PlayerIdentityConfiguration.from(root);
        assertEquals("standalone", defaultConfiguration.profileScope().tenantId());
        assertEquals(512, defaultConfiguration.maximumOnlineSessions());

        root.set("identity.tenant-id", "custom-tenant");
        PlayerIdentityConfiguration customConfiguration = PlayerIdentityConfiguration.from(root);
        assertEquals("custom-tenant", customConfiguration.profileScope().tenantId());
        assertEquals("standalone", customConfiguration.profileScope().networkId());
    }

    @Test
    void profileCacheIsThreadSafeBoundedLruAndExpiresEntries() {
        AtomicLong now = new AtomicLong();
        PlayerProfileCache cache = new PlayerProfileCache(2, 10, now::get);
        PlayerProfile first = profile("10000000-0000-0000-0000-000000000001", "First");
        PlayerProfile second = profile("10000000-0000-0000-0000-000000000002", "Second");
        PlayerProfile third = profile("10000000-0000-0000-0000-000000000003", "Third");

        cache.put(first);
        cache.put(second);
        assertEquals(first, cache.get(first.id()).orElseThrow());
        cache.put(third);
        assertEquals(2, cache.size());
        assertTrue(cache.get(first.id()).isPresent());
        assertTrue(cache.get(second.id()).isEmpty());

        PlayerProfile older = new PlayerProfile(
                first.id(),
                "OldName",
                first.firstSeenAt().minusSeconds(1),
                first.lastSeenAt().minusNanos(1_000)
        );
        cache.put(older);
        assertEquals("First", cache.get(first.id()).orElseThrow().currentUsername());
        cache.invalidate(first.id());
        assertTrue(cache.get(first.id()).isEmpty());
        now.set(10);
        assertTrue(cache.get(third.id()).isEmpty());
        assertEquals(0, cache.size());
        cache.clear();
        assertEquals(0, cache.size());
    }

    @Test
    void profileCacheRejectsAsyncReadResultsThatStartedBeforeInvalidation() {
        AtomicLong now = new AtomicLong();
        PlayerProfileCache cache = new PlayerProfileCache(2, 10, now::get);
        PlayerProfile stale = profile("10000000-0000-0000-0000-000000000010", "Before");
        PlayerProfile current = new PlayerProfile(
                stale.id(),
                "After",
                stale.firstSeenAt(),
                stale.lastSeenAt().plusSeconds(1)
        );
        long readGeneration = cache.generation();

        cache.invalidate(stale.id());
        cache.putIfGenerationMatches(stale, readGeneration);

        assertTrue(cache.get(stale.id()).isEmpty());

        long currentGeneration = cache.generation();
        cache.putIfGenerationMatches(current, currentGeneration);

        assertEquals(current, cache.get(current.id()).orElseThrow());
    }

    @Test
    void sessionRegistryCoalescesDuplicateJoinsRejectsStaleCallbacksAndCleansReconnects() {
        PlayerSessionRegistry registry = new PlayerSessionRegistry(2);
        UUID platformId = UUID.randomUUID();
        UUID externalId = UUID.randomUUID();
        IdentityEvidence evidence = IdentityEvidence.fromPaperSession(externalId, true);
        PlayerSessionRegistry.Begin initial = registry.begin(platformId, evidence, "First");
        PlayerSessionRegistry.Begin duplicate = registry.begin(platformId, evidence, "First");
        assertTrue(initial.start());
        assertFalse(duplicate.start());
        assertEquals(initial.entry(), duplicate.entry());

        IdentityEvidence offline = IdentityEvidence.fromPaperSession(externalId, false);
        PlayerSessionRegistry.Begin reconnect = registry.begin(platformId, offline, "First");
        assertTrue(reconnect.start());
        assertThrows(Exception.class, () -> initial.completion().get());
        assertEquals(PlayerSessionRegistry.Activation.SUPERSEDED,
                registry.activate(initial.entry(), session(initial.entry(), "10000000-0000-0000-0000-000000000001")));

        PlayerSession offlineSession = session(
                reconnect.entry(),
                "10000000-0000-0000-0000-000000000002"
        );
        assertEquals(PlayerSessionRegistry.Activation.ACTIVATED, registry.activate(reconnect.entry(), offlineSession));
        reconnect.completion().complete(offlineSession);
        assertTrue(registry.isCurrent(offlineSession));
        assertTrue(registry.onlineSession(offlineSession.playerId()).isPresent());

        assertTrue(registry.disconnect(platformId).isPresent());
        assertFalse(registry.isCurrent(offlineSession));
        PlayerSessionRegistry.Begin rapidReconnect = registry.begin(platformId, offline, "First");
        PlayerSession newSession = session(
                rapidReconnect.entry(),
                "10000000-0000-0000-0000-000000000002"
        );
        assertEquals(PlayerSessionRegistry.Activation.ACTIVATED,
                registry.activate(rapidReconnect.entry(), newSession));
        rapidReconnect.completion().complete(newSession);
        assertTrue(registry.disconnect(newSession).isPresent());
        assertTrue(registry.onlineSession(platformId).isEmpty());
        registry.close();
        assertThrows(PlayerIdentityException.class, () -> registry.begin(
                UUID.randomUUID(),
                evidence,
                "AfterClose"
        ));
    }

    @Test
    void sessionRegistryEnforcesItsCapacityWithoutEvictingOtherPlayers() {
        PlayerSessionRegistry registry = new PlayerSessionRegistry(1);
        IdentityEvidence evidence = IdentityEvidence.fromPaperSession(UUID.randomUUID(), true);
        PlayerSessionRegistry.Begin first = registry.begin(UUID.randomUUID(), evidence, "One");
        assertThrows(PlayerIdentityException.class, () ->
                registry.begin(UUID.randomUUID(), evidence, "Two"));
        assertFalse(first.completion().isDone());
        registry.close();
    }

    @Test
    void sessionRegistryCloseClearsActiveSessionIndexesAndInvalidatesTokens() {
        PlayerSessionRegistry registry = new PlayerSessionRegistry(2);
        UUID platformId = UUID.randomUUID();
        IdentityEvidence evidence = IdentityEvidence.fromPaperSession(platformId, true);
        PlayerSessionRegistry.Begin begin = registry.begin(platformId, evidence, "Closing");
        VaelithPlayerId playerId = new VaelithPlayerId(
                UUID.fromString("10000000-0000-0000-0000-000000000004")
        );
        Instant now = Instant.ofEpochSecond(1_800_000_000L);
        PlayerProfile profile = new PlayerProfile(playerId, "Closing", now, now);
        PlayerSession active = new PlayerSession(
                begin.entry().sessionId(),
                platformId,
                playerId,
                evidence.provider(),
                evidence.authenticationMethod(),
                evidence.assuranceSource(),
                "Closing",
                now,
                profile,
                false,
                java.util.Optional.empty()
        );
        assertEquals(PlayerSessionRegistry.Activation.ACTIVATED, registry.activate(begin.entry(), active));
        begin.completion().complete(active);

        registry.close();

        assertFalse(registry.isCurrent(active));
        assertTrue(registry.onlineSession(platformId).isEmpty());
        assertTrue(registry.onlineSession(playerId).isEmpty());
        assertEquals(active, begin.completion().join());
    }

    private static PlayerSession session(PlayerSessionRegistry.Entry entry, String playerId) {
        Instant now = Instant.ofEpochSecond(1_800_000_000L);
        VaelithPlayerId id = new VaelithPlayerId(UUID.fromString(playerId));
        PlayerProfile profile = new PlayerProfile(id, entry.username(), now, now);
        return new PlayerSession(
                entry.sessionId(),
                entry.platformPlayerId(),
                id,
                entry.evidence().provider(),
                entry.evidence().authenticationMethod(),
                entry.evidence().assuranceSource(),
                entry.username(),
                now,
                profile,
                false,
                java.util.Optional.empty()
        );
    }

    private static PlayerProfile profile(String id, String username) {
        Instant now = Instant.ofEpochSecond(1_800_000_000L);
        return new PlayerProfile(new VaelithPlayerId(UUID.fromString(id)), username, now, now);
    }
}
