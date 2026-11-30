package io.github.sairwhat.vaelith.core.identity;

import io.github.sairwhat.vaelith.core.scheduler.TaskHandle;
import io.github.sairwhat.vaelith.core.scheduler.VaelithScheduler;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

final class AuthServiceImpl implements AuthService {
    private final Object lock = new Object();
    private final PlayerIdentityService identities;
    private final VaelithScheduler scheduler;
    private final AuthServiceConfiguration configuration;
    private final Clock clock;
    private final LongSupplier nanoTime;
    private final AtomicLong generations = new AtomicLong();
    private final Map<UUID, Attempt> byConnection = new HashMap<>();
    private final Map<UUID, Attempt> byPlatformPlayer = new HashMap<>();
    private volatile boolean closed;

    AuthServiceImpl(
            PlayerIdentityService identities,
            VaelithScheduler scheduler,
            AuthServiceConfiguration configuration,
            Clock clock
    ) {
        this(identities, scheduler, configuration, clock, System::nanoTime);
    }

    AuthServiceImpl(
            PlayerIdentityService identities,
            VaelithScheduler scheduler,
            AuthServiceConfiguration configuration,
            Clock clock,
            LongSupplier nanoTime
    ) {
        this.identities = Objects.requireNonNull(identities, "identities");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    @Override
    public CompletionStage<AuthSession> authenticate(
            AuthenticationRequest request,
            VerifiedLoginEvidence evidence
    ) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(evidence, "evidence");
        if (!request.connectionId().equals(evidence.connectionId())
                || !request.platformPlayerId().equals(evidence.externalId())
                || evidence.authenticationMethod() != AuthenticationMethod.MOJANG_SESSION
                || (evidence.assuranceSource() != AssuranceSource.NATIVE_SERVER
                && evidence.assuranceSource() != AssuranceSource.TRUSTED_VELOCITY)) {
            return failed(AuthFailureReason.INVALID_EVIDENCE);
        }

        Attempt attempt;
        List<Attempt> superseded = new ArrayList<>(2);
        synchronized (lock) {
            if (closed) {
                return failed(AuthFailureReason.SHUTDOWN);
            }
            Set<Attempt> previous = new HashSet<>();
            Optional.ofNullable(byConnection.get(request.connectionId())).ifPresent(previous::add);
            Optional.ofNullable(byPlatformPlayer.get(request.platformPlayerId())).ifPresent(previous::add);
            if (byConnection.size() - previous.size() >= configuration.maximumSessions()) {
                return failed(AuthFailureReason.CAPACITY);
            }

            long generation;
            try {
                generation = generations.updateAndGet(Math::incrementExact);
            } catch (ArithmeticException overflow) {
                return failed(AuthFailureReason.CAPACITY);
            }
            for (Attempt old : previous) {
                removeLocked(old, AuthState.REVOKED);
                superseded.add(old);
            }

            attempt = new Attempt(request, evidence, generation);
            attempt.machine.transition(AuthState.EVIDENCE_VERIFIED);
            attempt.machine.transition(AuthState.IDENTITY_RESOLVING);
            byConnection.put(request.connectionId(), attempt);
            byPlatformPlayer.put(request.platformPlayerId(), attempt);
        }
        superseded.forEach(old -> {
            cancelExpiry(old);
            cancelTimeout(old);
            old.completion.completeExceptionally(failure(AuthFailureReason.SUPERSEDED));
        });

        if (!scheduleIdentityTimeout(attempt)) {
            return attempt.completion.minimalCompletionStage();
        }

        CompletionStage<PlayerProfile> resolution;
        try {
            resolution = Objects.requireNonNull(
                    identities.resolveIdentity(evidence.identityEvidence(), request.username()),
                    "identity resolution stage"
            );
        } catch (RuntimeException rejected) {
            deny(attempt, AuthFailureReason.IDENTITY_UNAVAILABLE);
            return attempt.completion.minimalCompletionStage();
        }
        resolution.whenComplete((profile, failure) -> {
            if (failure != null || profile == null) {
                deny(attempt, AuthFailureReason.IDENTITY_UNAVAILABLE);
                return;
            }
            activate(attempt, profile);
        });
        return attempt.completion.minimalCompletionStage();
    }

    private void activate(Attempt attempt, PlayerProfile profile) {
        Instant authenticatedAt = clock.instant();
        Instant expiresAt;
        try {
            expiresAt = authenticatedAt.plus(configuration.sessionLifetime());
        } catch (RuntimeException invalidClock) {
            deny(attempt, AuthFailureReason.SCHEDULER_UNAVAILABLE);
            return;
        }
        AuthSessionToken token = new AuthSessionToken(
                UUID.randomUUID(),
                attempt.request.connectionId(),
                attempt.generation
        );
        AuthSession session;
        long expiresAtNanos = nanoTime.getAsLong() + configuration.sessionLifetime().toNanos();
        try {
            session = new AuthSession(
                    token,
                    attempt.request.platformPlayerId(),
                    profile.id(),
                    IdentityProvider.MOJANG,
                    attempt.evidence.authenticationMethod(),
                    attempt.evidence.assuranceSource(),
                    authenticatedAt,
                    expiresAt
            );
        } catch (RuntimeException invalidEvidence) {
            deny(attempt, AuthFailureReason.INVALID_EVIDENCE);
            return;
        }

        boolean stillResolving;
        synchronized (lock) {
            stillResolving = !closed
                    && byConnection.get(attempt.request.connectionId()) == attempt
                    && byPlatformPlayer.get(attempt.request.platformPlayerId()) == attempt
                    && attempt.machine.state() == AuthState.IDENTITY_RESOLVING;
            if (stillResolving) {
                cancelTimeout(attempt);
                attempt.machine.transition(AuthState.AUTHENTICATED);
            }
        }
        if (!stillResolving) {
            deny(attempt, closed ? AuthFailureReason.SHUTDOWN : AuthFailureReason.SUPERSEDED);
            return;
        }

        TaskHandle expiry;
        try {
            expiry = Objects.requireNonNull(
                    scheduler.scheduleAsync(configuration.sessionLifetime(), () -> expire(attempt)),
                    "session expiry task"
            );
            if (expiry.isCancelled() || expiry.isDone()) {
                throw new IllegalStateException("session expiry task was not queued");
            }
        } catch (RuntimeException rejected) {
            deny(attempt, AuthFailureReason.SCHEDULER_UNAVAILABLE);
            return;
        }

        boolean activated;
        synchronized (lock) {
            if (!closed
                    && byConnection.get(attempt.request.connectionId()) == attempt
                    && byPlatformPlayer.get(attempt.request.platformPlayerId()) == attempt
                    && attempt.machine.state() == AuthState.AUTHENTICATED
                    && !isExpired(expiresAtNanos)) {
                attempt.session = session;
                attempt.expiry = expiry;
                attempt.expiresAtNanos = expiresAtNanos;
                attempt.machine.transition(AuthState.ACTIVE);
                activated = true;
            } else {
                activated = false;
            }
        }
        if (!activated) {
            expiry.cancel();
            deny(attempt, closed ? AuthFailureReason.SHUTDOWN : AuthFailureReason.SUPERSEDED);
            return;
        }
        attempt.completion.complete(session);
    }

    private void expire(Attempt attempt) {
        synchronized (lock) {
            if (byConnection.get(attempt.request.connectionId()) == attempt
                    && attempt.machine.state() == AuthState.ACTIVE) {
                removeLocked(attempt, AuthState.EXPIRED);
            }
        }
    }

    private boolean scheduleIdentityTimeout(Attempt attempt) {
        TaskHandle timeout;
        try {
            timeout = Objects.requireNonNull(
                    scheduler.scheduleAsync(
                            configuration.identityResolutionTimeout(),
                            () -> timeoutIdentityResolution(attempt)
                    ),
                    "identity timeout task"
            );
        } catch (RuntimeException rejected) {
            deny(attempt, AuthFailureReason.SCHEDULER_UNAVAILABLE);
            return false;
        }

        boolean accepted;
        synchronized (lock) {
            accepted = !closed
                    && byConnection.get(attempt.request.connectionId()) == attempt
                    && attempt.machine.state() == AuthState.IDENTITY_RESOLVING
                    && !timeout.isDone()
                    && !timeout.isCancelled();
            if (accepted) {
                attempt.timeout = timeout;
            }
        }
        if (!accepted) {
            timeout.cancel();
            if (attempt.machine.state() == AuthState.IDENTITY_RESOLVING) {
                deny(attempt, closed ? AuthFailureReason.SHUTDOWN : AuthFailureReason.SCHEDULER_UNAVAILABLE);
            }
        }
        return accepted;
    }

    private void timeoutIdentityResolution(Attempt attempt) {
        boolean timedOut = false;
        synchronized (lock) {
            if (byConnection.get(attempt.request.connectionId()) == attempt
                    && attempt.machine.state() == AuthState.IDENTITY_RESOLVING) {
                removeLocked(attempt, AuthState.DENIED);
                timedOut = true;
            }
        }
        if (timedOut) {
            cancelTimeout(attempt);
            attempt.completion.completeExceptionally(failure(AuthFailureReason.TIMEOUT));
        }
    }

    private void deny(Attempt attempt, AuthFailureReason reason) {
        synchronized (lock) {
            if (byConnection.get(attempt.request.connectionId()) == attempt
                    && (attempt.machine.state() == AuthState.IDENTITY_RESOLVING
                    || attempt.machine.state() == AuthState.AUTHENTICATED)) {
                removeLocked(attempt, AuthState.DENIED);
            } else if (attempt.machine.state() == AuthState.IDENTITY_RESOLVING
                    || attempt.machine.state() == AuthState.AUTHENTICATED) {
                attempt.machine.transition(AuthState.DENIED);
            }
        }
        cancelTimeout(attempt);
        cancelExpiry(attempt);
        attempt.completion.completeExceptionally(failure(reason));
    }

    @Override
    public Optional<AuthSession> currentSession(UUID connectionId) {
        Objects.requireNonNull(connectionId, "connectionId");
        synchronized (lock) {
            Attempt attempt = byConnection.get(connectionId);
            if (attempt == null || attempt.machine.state() != AuthState.ACTIVE) {
                return Optional.empty();
            }
            if (isExpired(attempt.expiresAtNanos)) {
                removeLocked(attempt, AuthState.EXPIRED);
                cancelExpiry(attempt);
                return Optional.empty();
            }
            return Optional.of(attempt.session);
        }
    }

    @Override
    public boolean isCurrent(AuthSessionToken token) {
        Objects.requireNonNull(token, "token");
        synchronized (lock) {
            Attempt attempt = byConnection.get(token.connectionId());
            if (attempt == null
                    || attempt.machine.state() != AuthState.ACTIVE
                    || !attempt.session.token().equals(token)) {
                return false;
            }
            if (isExpired(attempt.expiresAtNanos)) {
                removeLocked(attempt, AuthState.EXPIRED);
                cancelExpiry(attempt);
                return false;
            }
            return true;
        }
    }

    @Override
    public boolean disconnect(UUID connectionId) {
        Objects.requireNonNull(connectionId, "connectionId");
        Attempt disconnected;
        synchronized (lock) {
            disconnected = byConnection.get(connectionId);
            if (disconnected == null) {
                return false;
            }
            AuthState state = disconnected.machine.state();
            removeLocked(disconnected, state == AuthState.ACTIVE ? AuthState.ENDED : AuthState.DENIED);
        }
        cancelTimeout(disconnected);
        cancelExpiry(disconnected);
        if (!disconnected.completion.isDone()) {
            disconnected.completion.completeExceptionally(failure(AuthFailureReason.DISCONNECTED));
        }
        return true;
    }

    @Override
    public boolean endSession(AuthSessionToken token) {
        return terminate(token, AuthState.ENDED);
    }

    @Override
    public boolean revokeSession(AuthSessionToken token) {
        return terminate(token, AuthState.REVOKED);
    }

    private boolean terminate(AuthSessionToken token, AuthState terminalState) {
        Objects.requireNonNull(token, "token");
        Attempt ended;
        synchronized (lock) {
            ended = byConnection.get(token.connectionId());
            if (ended == null
                    || ended.machine.state() != AuthState.ACTIVE
                    || !ended.session.token().equals(token)) {
                return false;
            }
            removeLocked(ended, terminalState);
        }
        cancelExpiry(ended);
        return true;
    }

    @Override
    public void close() {
        List<Attempt> pending;
        synchronized (lock) {
            if (closed) {
                return;
            }
            closed = true;
            pending = List.copyOf(byConnection.values());
            for (Attempt attempt : pending) {
                removeLocked(
                        attempt,
                        attempt.machine.state() == AuthState.ACTIVE ? AuthState.REVOKED : AuthState.DENIED
                );
            }
        }
        for (Attempt attempt : pending) {
            cancelTimeout(attempt);
            cancelExpiry(attempt);
            if (!attempt.completion.isDone()) {
                attempt.completion.completeExceptionally(failure(AuthFailureReason.SHUTDOWN));
            }
        }
    }

    private void removeLocked(Attempt attempt, AuthState terminalState) {
        byConnection.remove(attempt.request.connectionId(), attempt);
        byPlatformPlayer.remove(attempt.request.platformPlayerId(), attempt);
        AuthState state = attempt.machine.state();
        if (state == AuthState.ACTIVE) {
            attempt.machine.transition(terminalState);
        } else if (state == AuthState.IDENTITY_RESOLVING || state == AuthState.AUTHENTICATED) {
            attempt.machine.transition(AuthState.DENIED);
        }
    }

    private boolean isExpired(long expiresAtNanos) {
        return nanoTime.getAsLong() - expiresAtNanos >= 0;
    }

    private static void cancelTimeout(Attempt attempt) {
        TaskHandle task = attempt.timeout;
        if (task != null) {
            task.cancel();
            attempt.timeout = null;
        }
    }

    private static void cancelExpiry(Attempt attempt) {
        TaskHandle task = attempt.expiry;
        if (task != null) {
            task.cancel();
            attempt.expiry = null;
        }
    }

    private static CompletionStage<AuthSession> failed(AuthFailureReason reason) {
        return CompletableFuture.failedStage(failure(reason));
    }

    private static AuthenticationException failure(AuthFailureReason reason) {
        return new AuthenticationException(reason);
    }

    private static final class Attempt {
        private final AuthenticationRequest request;
        private final VerifiedLoginEvidence evidence;
        private final long generation;
        private final AuthStateMachine machine = new AuthStateMachine();
        private final CompletableFuture<AuthSession> completion = new CompletableFuture<>();
        private AuthSession session;
        private TaskHandle expiry;
        private TaskHandle timeout;
        private long expiresAtNanos;

        private Attempt(AuthenticationRequest request, VerifiedLoginEvidence evidence, long generation) {
            this.request = request;
            this.evidence = evidence;
            this.generation = generation;
        }
    }
}
