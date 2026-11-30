package io.github.sairwhat.vaelith.core.identity;

import io.github.sairwhat.vaelith.core.scheduler.TaskHandle;
import io.github.sairwhat.vaelith.core.scheduler.VaelithScheduler;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthServiceContractTest {
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final VaelithPlayerId PROFILE_ID = new VaelithPlayerId(
            UUID.fromString("10000000-0000-0000-0000-000000000091")
    );

    @Test
    void nativeAndProxyEvidenceShareCanonicalIdentityAndMethodButRetainAssuranceSource() throws Exception {
        FakeIdentityService identities = new FakeIdentityService();
        FakeScheduler scheduler = new FakeScheduler();
        Clock clock = Clock.fixed(NOW, java.time.ZoneOffset.UTC);
        AuthService service = service(identities, scheduler, clock, 4);
        UUID playerId = UUID.randomUUID();

        UUID nativeConnection = UUID.randomUUID();
        AuthSession nativeSession = await(service.authenticate(
                new AuthenticationRequest(nativeConnection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(nativeConnection, playerId)
        ));
        assertEquals(PROFILE_ID, nativeSession.playerId());
        assertEquals(IdentityProvider.MOJANG, nativeSession.identityProvider());
        assertEquals(AuthenticationMethod.MOJANG_SESSION, nativeSession.authenticationMethod());
        assertEquals(AssuranceSource.NATIVE_SERVER, nativeSession.assuranceSource());
        assertTrue(service.isCurrent(nativeSession.token()));
        assertTrue(service.endSession(nativeSession.token()));
        assertFalse(service.isCurrent(nativeSession.token()));

        UUID proxyConnection = UUID.randomUUID();
        AuthSession proxySession = await(service.authenticate(
                new AuthenticationRequest(proxyConnection, playerId, "Player"),
                VerifiedLoginEvidence.trustedVelocityMojangSession(proxyConnection, playerId)
        ));
        assertEquals(nativeSession.playerId(), proxySession.playerId());
        assertEquals(IdentityProvider.MOJANG, proxySession.identityProvider());
        assertEquals(AuthenticationMethod.MOJANG_SESSION, proxySession.authenticationMethod());
        assertEquals(AssuranceSource.TRUSTED_VELOCITY, proxySession.assuranceSource());
        assertNotEquals(nativeSession.generation(), proxySession.generation());
        assertEquals(2, identities.resolvedEvidence.size());
        assertTrue(identities.resolvedEvidence.stream().allMatch(evidence ->
                evidence.provider() == IdentityProvider.MOJANG
                        && evidence.authenticationMethod() == AuthenticationMethod.MOJANG_SESSION));
        assertTrue(service.revokeSession(proxySession.token()));
        assertFalse(service.isCurrent(proxySession.token()));
        service.close();
    }

    @Test
    void verifiedAuthenticationEvidenceHasNoPublicConstructionPath() {
        assertEquals(0, VerifiedLoginEvidence.class.getConstructors().length);
        assertEquals(0, IdentityEvidence.class.getConstructors().length);
        assertThrows(NoSuchMethodException.class, () -> VerifiedLoginEvidence.class.getMethod(
                "nativeServerMojangSession",
                UUID.class,
                UUID.class
        ));
        assertThrows(NoSuchMethodException.class, () -> VerifiedLoginEvidence.class.getMethod(
                "trustedVelocityMojangSession",
                UUID.class,
                UUID.class
        ));
    }

    @Test
    void mismatchedSubjectOrConnectionIsRejectedBeforeIdentityResolution() throws Exception {
        FakeIdentityService identities = new FakeIdentityService();
        AuthService service = service(identities, new FakeScheduler(), Clock.fixed(NOW, java.time.ZoneOffset.UTC), 2);
        UUID connection = UUID.randomUUID();
        UUID requestPlayer = UUID.randomUUID();
        UUID otherPlayer = UUID.randomUUID();

        assertEquals(AuthFailureReason.INVALID_EVIDENCE, failure(service.authenticate(
                new AuthenticationRequest(connection, requestPlayer, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(connection, otherPlayer)
        )).reason());
        assertEquals(AuthFailureReason.INVALID_EVIDENCE, failure(service.authenticate(
                new AuthenticationRequest(connection, requestPlayer, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(UUID.randomUUID(), requestPlayer)
        )).reason());
        assertEquals(0, identities.resolvedEvidence.size());
        assertTrue(service.currentSession(connection).isEmpty());
        service.close();
    }

    @Test
    void reconnectGenerationFencesLateIdentityCallbacksAndSessionExpiryClearsCurrentToken() throws Exception {
        FakeIdentityService identities = new FakeIdentityService();
        CompletableFuture<PlayerProfile> firstResolution = new CompletableFuture<>();
        CompletableFuture<PlayerProfile> secondResolution = new CompletableFuture<>();
        identities.resolutions.add(firstResolution);
        identities.resolutions.add(secondResolution);
        FakeScheduler scheduler = new FakeScheduler();
        Clock clock = Clock.fixed(NOW, java.time.ZoneOffset.UTC);
        AtomicLong monotonicNanos = new AtomicLong();
        AuthService service = service(identities, scheduler, clock, 2, monotonicNanos::get);
        UUID playerId = UUID.randomUUID();
        UUID firstConnection = UUID.randomUUID();
        UUID secondConnection = UUID.randomUUID();

        CompletionStage<AuthSession> stale = service.authenticate(
                new AuthenticationRequest(firstConnection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(firstConnection, playerId)
        );
        CompletionStage<AuthSession> current = service.authenticate(
                new AuthenticationRequest(secondConnection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(secondConnection, playerId)
        );
        assertEquals(AuthFailureReason.SUPERSEDED, failure(stale).reason());

        firstResolution.complete(profile("Late"));
        assertTrue(service.currentSession(firstConnection).isEmpty());
        secondResolution.complete(profile("Current"));
        AuthSession active = await(current);
        assertTrue(active.generation() > 1);
        assertTrue(service.isCurrent(active.token()));

        monotonicNanos.set(Duration.ofMinutes(10).toNanos() + 1);
        assertFalse(service.isCurrent(active.token()));
        assertTrue(service.currentSession(secondConnection).isEmpty());
        assertTrue(scheduler.pending.isEmpty());
        service.close();
    }

    @Test
    void identityFailureSchedulerFailureAndShutdownFailClosed() throws Exception {
        FakeIdentityService failedIdentity = new FakeIdentityService();
        failedIdentity.resolutions.add(CompletableFuture.failedFuture(new IllegalStateException("storage detail")));
        AuthService service = service(
                failedIdentity,
                new FakeScheduler(),
                Clock.fixed(NOW, java.time.ZoneOffset.UTC),
                2
        );
        UUID playerId = UUID.randomUUID();
        UUID connection = UUID.randomUUID();
        assertEquals(AuthFailureReason.IDENTITY_UNAVAILABLE, failure(service.authenticate(
                new AuthenticationRequest(connection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(connection, playerId)
        )).reason());
        assertTrue(service.currentSession(connection).isEmpty());
        service.close();

        FakeScheduler rejectingScheduler = new FakeScheduler();
        rejectingScheduler.rejectAsync = true;
        AuthService noExpiry = service(
                new FakeIdentityService(),
                rejectingScheduler,
                Clock.fixed(NOW, java.time.ZoneOffset.UTC),
                2
        );
        UUID noExpiryConnection = UUID.randomUUID();
        assertEquals(AuthFailureReason.SCHEDULER_UNAVAILABLE, failure(noExpiry.authenticate(
                new AuthenticationRequest(noExpiryConnection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(noExpiryConnection, playerId)
        )).reason());
        assertTrue(noExpiry.currentSession(noExpiryConnection).isEmpty());
        noExpiry.close();

        FakeIdentityService pendingIdentity = new FakeIdentityService();
        CompletableFuture<PlayerProfile> pendingProfile = new CompletableFuture<>();
        pendingIdentity.resolutions.add(pendingProfile);
        AuthService closing = service(
                pendingIdentity,
                new FakeScheduler(),
                Clock.fixed(NOW, java.time.ZoneOffset.UTC),
                2
        );
        UUID pendingConnection = UUID.randomUUID();
        CompletionStage<AuthSession> pending = closing.authenticate(
                new AuthenticationRequest(pendingConnection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(pendingConnection, playerId)
        );
        closing.close();
        assertEquals(AuthFailureReason.SHUTDOWN, failure(pending).reason());
        pendingProfile.complete(profile("AfterClose"));
        assertTrue(closing.currentSession(pendingConnection).isEmpty());
    }

    @Test
    void capacityIsBoundedAndActiveSessionsAreClearedOnShutdown() throws Exception {
        FakeIdentityService identities = new FakeIdentityService();
        CompletableFuture<PlayerProfile> pendingProfile = new CompletableFuture<>();
        identities.resolutions.add(pendingProfile);
        FakeScheduler scheduler = new FakeScheduler();
        AuthService service = service(identities, scheduler, Clock.fixed(NOW, java.time.ZoneOffset.UTC), 1);
        UUID firstPlayer = UUID.randomUUID();
        UUID firstConnection = UUID.randomUUID();
        CompletionStage<AuthSession> first = service.authenticate(
                new AuthenticationRequest(firstConnection, firstPlayer, "First"),
                VerifiedLoginEvidence.nativeServerMojangSession(firstConnection, firstPlayer)
        );
        UUID secondPlayer = UUID.randomUUID();
        UUID secondConnection = UUID.randomUUID();
        assertEquals(AuthFailureReason.CAPACITY, failure(service.authenticate(
                new AuthenticationRequest(secondConnection, secondPlayer, "Second"),
                VerifiedLoginEvidence.nativeServerMojangSession(secondConnection, secondPlayer)
        )).reason());

        pendingProfile.complete(profile("First"));
        AuthSession active = await(first);
        service.close();
        assertFalse(service.isCurrent(active.token()));
        assertTrue(service.currentSession(firstConnection).isEmpty());
        assertTrue(scheduler.pending.isEmpty());
    }

    @Test
    void identityResolutionTimeoutDeniesAndReleasesItsBoundedSlot() throws Exception {
        FakeIdentityService identities = new FakeIdentityService();
        identities.resolutions.add(new CompletableFuture<>());
        FakeScheduler scheduler = new FakeScheduler();
        AuthService service = service(identities, scheduler, Clock.fixed(NOW, java.time.ZoneOffset.UTC), 1);
        UUID playerId = UUID.randomUUID();
        UUID connection = UUID.randomUUID();

        CompletionStage<AuthSession> pending = service.authenticate(
                new AuthenticationRequest(connection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(connection, playerId)
        );
        scheduler.runNext();
        assertEquals(AuthFailureReason.TIMEOUT, failure(pending).reason());
        assertTrue(service.currentSession(connection).isEmpty());
        assertTrue(scheduler.pending.isEmpty());
        service.close();
    }

    @Test
    void disconnectInvalidatesPendingCallbacksAndActiveSessions() throws Exception {
        FakeIdentityService identities = new FakeIdentityService();
        CompletableFuture<PlayerProfile> pendingProfile = new CompletableFuture<>();
        identities.resolutions.add(pendingProfile);
        FakeScheduler scheduler = new FakeScheduler();
        AuthService service = service(identities, scheduler, Clock.fixed(NOW, java.time.ZoneOffset.UTC), 2);
        UUID playerId = UUID.randomUUID();
        UUID pendingConnection = UUID.randomUUID();

        CompletionStage<AuthSession> pending = service.authenticate(
                new AuthenticationRequest(pendingConnection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(pendingConnection, playerId)
        );
        assertTrue(service.disconnect(pendingConnection));
        assertEquals(AuthFailureReason.DISCONNECTED, failure(pending).reason());
        pendingProfile.complete(profile("Late"));
        assertTrue(service.currentSession(pendingConnection).isEmpty());

        UUID activeConnection = UUID.randomUUID();
        AuthSession active = await(service.authenticate(
                new AuthenticationRequest(activeConnection, playerId, "Player"),
                VerifiedLoginEvidence.nativeServerMojangSession(activeConnection, playerId)
        ));
        assertTrue(service.disconnect(activeConnection));
        assertFalse(service.isCurrent(active.token()));
        assertTrue(service.currentSession(activeConnection).isEmpty());
        assertFalse(service.disconnect(activeConnection));
        service.close();
    }

    @Test
    void stateMachineRejectsSkippedAndPostTerminalTransitions() {
        AuthStateMachine machine = new AuthStateMachine();
        assertThrows(IllegalStateException.class, () -> machine.transition(AuthState.ACTIVE));
        machine.transition(AuthState.EVIDENCE_VERIFIED);
        machine.transition(AuthState.IDENTITY_RESOLVING);
        machine.transition(AuthState.AUTHENTICATED);
        machine.transition(AuthState.ACTIVE);
        machine.transition(AuthState.REVOKED);
        assertThrows(IllegalStateException.class, () -> machine.transition(AuthState.ACTIVE));
        assertEquals(AuthState.REVOKED, machine.state());
    }

    @Test
    void serviceConfigurationRequiresBoundedPositiveCapacityAndLifetime() {
        assertThrows(IllegalArgumentException.class,
                () -> new AuthServiceConfiguration(0, Duration.ofMinutes(1), Duration.ofSeconds(30)));
        assertThrows(IllegalArgumentException.class,
                () -> new AuthServiceConfiguration(1, Duration.ZERO, Duration.ofSeconds(30)));
        assertThrows(IllegalArgumentException.class,
                () -> new AuthServiceConfiguration(1, Duration.ofDays(2), Duration.ofSeconds(30)));
        assertThrows(IllegalArgumentException.class,
                () -> new AuthServiceConfiguration(1, Duration.ofMinutes(1), Duration.ofMinutes(6)));
        assertEquals(Duration.ofMinutes(10),
                new AuthServiceConfiguration(4, Duration.ofMinutes(10), Duration.ofSeconds(30))
                        .sessionLifetime());
    }

    private static AuthService service(
            PlayerIdentityService identities,
            FakeScheduler scheduler,
            Clock clock,
            int maximumSessions
    ) {
        return service(identities, scheduler, clock, maximumSessions, System::nanoTime);
    }

    private static AuthService service(
            PlayerIdentityService identities,
            FakeScheduler scheduler,
            Clock clock,
            int maximumSessions,
            java.util.function.LongSupplier nanoTime
    ) {
        return new AuthServiceImpl(
                identities,
                scheduler,
                new AuthServiceConfiguration(maximumSessions, Duration.ofMinutes(10), Duration.ofSeconds(30)),
                clock,
                nanoTime
        );
    }

    private static PlayerProfile profile(String name) {
        return new PlayerProfile(PROFILE_ID, name, NOW, NOW);
    }

    private static AuthenticationException failure(CompletionStage<?> stage) throws Exception {
        try {
            stage.toCompletableFuture().get();
        } catch (java.util.concurrent.ExecutionException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof AuthenticationException authenticationFailure) {
                return authenticationFailure;
            }
            throw new AssertionError("Expected an AuthenticationException", cause);
        }
        throw new AssertionError("Expected authentication to fail");
    }

    private static <T> T await(CompletionStage<T> stage) throws Exception {
        return stage.toCompletableFuture().get();
    }

    private static final class FakeIdentityService implements PlayerIdentityService {
        private final ArrayDeque<CompletableFuture<PlayerProfile>> resolutions = new ArrayDeque<>();
        private final java.util.ArrayList<IdentityEvidence> resolvedEvidence = new java.util.ArrayList<>();

        @Override
        public CompletionStage<PlayerProfile> resolveIdentity(IdentityEvidence evidence, String username) {
            resolvedEvidence.add(evidence);
            CompletableFuture<PlayerProfile> resolution = resolutions.poll();
            return resolution == null ? CompletableFuture.completedFuture(profile(username)) : resolution;
        }

        @Override
        public CompletionStage<PlayerSession> openSession(UUID id, IdentityEvidence evidence, String username) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PlayerSession> disconnect(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PlayerSession> disconnect(PlayerSession session) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isCurrent(PlayerSession session) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PlayerSession> onlineSession(UUID id) {
            return Optional.empty();
        }

        @Override
        public Optional<PlayerSession> onlineSession(VaelithPlayerId id) {
            return Optional.empty();
        }

        @Override
        public CompletionStage<Optional<PlayerProfile>> findById(VaelithPlayerId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletionStage<Optional<PlayerProfile>> findByIdentity(IdentityProvider provider, UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletionStage<List<UsernameHistoryEntry>> usernameHistory(VaelithPlayerId id, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletionStage<List<PlayerIdentityMapping>> identityMappings(VaelithPlayerId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletionStage<Optional<String>> preference(VaelithPlayerId id, String key) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletionStage<Void> setPreference(VaelithPlayerId id, String key, String value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletionStage<Void> removePreference(VaelithPlayerId id, String key) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
        }
    }

    private static final class FakeScheduler implements VaelithScheduler {
        private final ArrayDeque<ScheduledTask> pending = new ArrayDeque<>();
        private boolean rejectAsync;

        @Override
        public TaskHandle scheduleEntity(Entity entity, long delayTicks, java.util.function.Consumer<? super Entity> action, Runnable retired) {
            throw new UnsupportedOperationException();
        }

        @Override
        public TaskHandle scheduleRegion(Location location, long delayTicks, Runnable action) {
            throw new UnsupportedOperationException();
        }

        @Override
        public TaskHandle scheduleGlobal(long delayTicks, Runnable action) {
            throw new UnsupportedOperationException();
        }

        @Override
        public TaskHandle scheduleAsync(Duration delay, Runnable action) {
            if (rejectAsync) {
                throw new IllegalStateException("test scheduler rejection");
            }
            ScheduledTask task = new ScheduledTask(this, action);
            pending.add(task);
            return task;
        }

        private void runNext() {
            while (!pending.isEmpty()) {
                ScheduledTask task = pending.remove();
                if (!task.isCancelled()) {
                    task.action.run();
                    task.done = true;
                    return;
                }
            }
            throw new AssertionError("Expected a pending scheduler task");
        }

        @Override
        public void close() {
            pending.forEach(ScheduledTask::cancel);
            pending.clear();
        }
    }

    private static final class ScheduledTask implements TaskHandle {
        private final FakeScheduler owner;
        private final Runnable action;
        private boolean cancelled;
        private boolean done;

        private ScheduledTask(FakeScheduler owner, Runnable action) {
            this.owner = owner;
            this.action = action;
        }

        @Override
        public boolean cancel() {
            if (done || cancelled) {
                return false;
            }
            cancelled = true;
            owner.pending.remove(this);
            return true;
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        @Override
        public boolean isDone() {
            return cancelled || done;
        }
    }

}
