package io.github.sairwhat.vaelith.core.identity;

import io.github.sairwhat.vaelith.core.storage.StorageScope;
import io.github.sairwhat.vaelith.core.storage.StorageService;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

final class PlayerIdentityServiceImpl implements PlayerIdentityService {
    private static final int MAX_HISTORY_LIMIT = 1_000;
    private static final int MAX_PREFERENCE_VALUE_CODE_POINTS = 1_024;
    private static final Pattern PREFERENCE_KEY = Pattern.compile("[a-z][a-z0-9_.-]{0,63}");
    private static final long PROFILE_CACHE_TTL_NANOS = TimeUnit.MINUTES.toNanos(2);

    private final Object lifecycleLock = new Object();
    private final StorageService storage;
    private final StorageScope profileScope;
    private final JdbcPlayerIdentityRepository repository = new JdbcPlayerIdentityRepository();
    private final PlayerSessionRegistry sessions;
    private final PlayerProfileCache profileCache;
    private final Clock clock;
    private final AtomicLong lastObservedAtMicros = new AtomicLong();
    private boolean closed;

    PlayerIdentityServiceImpl(
            StorageService storage,
            PlayerIdentityConfiguration configuration,
            Clock clock
    ) {
        this.storage = Objects.requireNonNull(storage, "storage");
        Objects.requireNonNull(configuration, "configuration");
        this.profileScope = configuration.profileScope();
        this.sessions = new PlayerSessionRegistry(configuration.maximumOnlineSessions());
        this.profileCache = new PlayerProfileCache(
                configuration.maximumCachedProfiles(),
                PROFILE_CACHE_TTL_NANOS,
                System::nanoTime
        );
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public CompletionStage<PlayerSession> openSession(
            UUID platformPlayerId,
            IdentityEvidence evidence,
            String username
    ) {
        Objects.requireNonNull(platformPlayerId, "platformPlayerId");
        Objects.requireNonNull(evidence, "evidence");
        String checkedUsername = PlayerName.validate(username);
        PlayerSessionRegistry.Begin begin;
        long observedAtMicros;
        synchronized (lifecycleLock) {
            if (closed) {
                return CompletableFuture.failedStage(new PlayerIdentityException("Player identity service is closed"));
            }
            try {
                begin = sessions.begin(platformPlayerId, evidence, checkedUsername);
            } catch (RuntimeException rejected) {
                return CompletableFuture.failedStage(rejected);
            }
            if (!begin.start()) {
                return begin.completion().minimalCompletionStage();
            }
            observedAtMicros = nextObservedAtMicros();
        }

        PlayerSessionRegistry.Entry entry = begin.entry();
        CompletionStage<JdbcPlayerIdentityRepository.Resolution> resolution = submit(
                transaction -> repository.resolve(
                        transaction,
                        evidence,
                        checkedUsername,
                        observedAtMicros
                )
        );

        resolution.whenComplete((resolved, failure) -> {
            if (failure != null) {
                sessions.fail(entry, unwrap(failure));
                return;
            }
            try {
                PlayerSession session = new PlayerSession(
                        entry.sessionId(),
                        entry.platformPlayerId(),
                        resolved.profile().id(),
                        evidence.provider(),
                        evidence.authenticationMethod(),
                        evidence.assuranceSource(),
                        checkedUsername,
                        JdbcPlayerIdentityRepository.fromEpochMicros(observedAtMicros),
                        resolved.profile(),
                        resolved.created(),
                        resolved.previousUsername()
                );
                PlayerSessionRegistry.Activation activation;
                synchronized (lifecycleLock) {
                    if (closed) {
                        sessions.fail(
                                entry,
                                new PlayerIdentityException("Player identity service closed during profile load")
                        );
                        return;
                    }
                    profileCache.invalidate(resolved.profile().id());
                    activation = sessions.activate(entry, session);
                    if (activation == PlayerSessionRegistry.Activation.ACTIVATED) {
                        profileCache.put(resolved.profile());
                    }
                }
                switch (activation) {
                    case ACTIVATED -> begin.completion().complete(session);
                    case SUPERSEDED -> sessions.fail(entry, new PlayerSessionSupersededException());
                    case DUPLICATE_IDENTITY -> sessions.fail(entry, new DuplicatePlayerSessionException());
                }
            } catch (Throwable callbackFailure) {
                sessions.fail(entry, callbackFailure);
            }
        });
        return begin.completion().minimalCompletionStage();
    }

    @Override
    public CompletionStage<PlayerProfile> resolveIdentity(IdentityEvidence evidence, String username) {
        Objects.requireNonNull(evidence, "evidence");
        String checkedUsername = PlayerName.validate(username);
        long observedAtMicros;
        synchronized (lifecycleLock) {
            if (closed) {
                return CompletableFuture.failedStage(
                        new PlayerIdentityException("Player identity service is closed")
                );
            }
            observedAtMicros = nextObservedAtMicros();
        }
        return submit(transaction -> repository.resolve(
                        transaction,
                        evidence,
                        checkedUsername,
                        observedAtMicros
                ))
                .thenApply(resolution -> {
                    synchronized (lifecycleLock) {
                        if (!closed) {
                            profileCache.invalidate(resolution.profile().id());
                            profileCache.put(resolution.profile());
                        }
                    }
                    return resolution.profile();
                });
    }

    @Override
    public Optional<PlayerSession> disconnect(UUID platformPlayerId) {
        synchronized (lifecycleLock) {
            if (closed) {
                return Optional.empty();
            }
            return sessions.disconnect(platformPlayerId);
        }
    }

    @Override
    public Optional<PlayerSession> disconnect(PlayerSession session) {
        Objects.requireNonNull(session, "session");
        synchronized (lifecycleLock) {
            if (closed) {
                return Optional.empty();
            }
            return sessions.disconnect(session);
        }
    }

    @Override
    public boolean isCurrent(PlayerSession session) {
        Objects.requireNonNull(session, "session");
        synchronized (lifecycleLock) {
            return !closed && sessions.isCurrent(session);
        }
    }

    @Override
    public Optional<PlayerSession> onlineSession(UUID platformPlayerId) {
        synchronized (lifecycleLock) {
            return closed ? Optional.empty() : sessions.onlineSession(platformPlayerId);
        }
    }

    @Override
    public Optional<PlayerSession> onlineSession(VaelithPlayerId playerId) {
        synchronized (lifecycleLock) {
            return closed ? Optional.empty() : sessions.onlineSession(playerId);
        }
    }

    @Override
    public CompletionStage<Optional<PlayerProfile>> findById(VaelithPlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        long cacheGeneration;
        synchronized (lifecycleLock) {
            if (closed) {
                return CompletableFuture.failedStage(new PlayerIdentityException("Player identity service is closed"));
            }
            Optional<PlayerProfile> cached = profileCache.get(playerId);
            if (cached.isPresent()) {
                return CompletableFuture.completedStage(cached);
            }
            cacheGeneration = profileCache.generation();
        }
        return submit(transaction -> repository.findById(transaction, playerId))
                .thenApply(profile -> {
                    profile.ifPresent(value -> cacheIfOpen(value, cacheGeneration));
                    return profile;
                });
    }

    @Override
    public CompletionStage<Optional<PlayerProfile>> findByIdentity(IdentityProvider provider, UUID externalId) {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(externalId, "externalId");
        long cacheGeneration;
        synchronized (lifecycleLock) {
            if (closed) {
                return CompletableFuture.failedStage(new PlayerIdentityException("Player identity service is closed"));
            }
            cacheGeneration = profileCache.generation();
        }
        return submit(
                transaction -> repository.findByIdentity(transaction, provider, externalId)
        ).thenApply(profile -> {
            profile.ifPresent(value -> cacheIfOpen(value, cacheGeneration));
            return profile;
        });
    }

    @Override
    public CompletionStage<List<UsernameHistoryEntry>> usernameHistory(VaelithPlayerId playerId, int limit) {
        Objects.requireNonNull(playerId, "playerId");
        if (limit < 1 || limit > MAX_HISTORY_LIMIT) {
            return CompletableFuture.failedStage(
                    new IllegalArgumentException("username history limit must be between 1 and " + MAX_HISTORY_LIMIT)
            );
        }
        return submit(
                transaction -> repository.usernameHistory(transaction, playerId, limit)
        );
    }

    @Override
    public CompletionStage<List<PlayerIdentityMapping>> identityMappings(VaelithPlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return submit(
                transaction -> repository.identityMappings(transaction, playerId)
        );
    }

    @Override
    public CompletionStage<Optional<String>> preference(VaelithPlayerId playerId, String key) {
        Objects.requireNonNull(playerId, "playerId");
        String checkedKey = validatePreferenceKey(key);
        return submit(
                transaction -> repository.preference(transaction, playerId, checkedKey)
        );
    }

    @Override
    public CompletionStage<Void> setPreference(VaelithPlayerId playerId, String key, String value) {
        Objects.requireNonNull(playerId, "playerId");
        String checkedKey = validatePreferenceKey(key);
        String checkedValue = validatePreferenceValue(value);
        long updatedAtMicros = nextObservedAtMicros();
        return submit(transaction -> {
            repository.setPreference(transaction, playerId, checkedKey, checkedValue, updatedAtMicros);
            return null;
        });
    }

    @Override
    public CompletionStage<Void> removePreference(VaelithPlayerId playerId, String key) {
        Objects.requireNonNull(playerId, "playerId");
        String checkedKey = validatePreferenceKey(key);
        return submit(transaction -> {
            repository.removePreference(transaction, playerId, checkedKey);
            return null;
        });
    }

    @Override
    public void close() {
        synchronized (lifecycleLock) {
            if (closed) {
                return;
            }
            closed = true;
            sessions.close();
            profileCache.clear();
        }
    }

    private <T> CompletionStage<T> submit(io.github.sairwhat.vaelith.core.storage.TransactionWork<T> work) {
        synchronized (lifecycleLock) {
            if (closed) {
                return CompletableFuture.failedStage(
                        new PlayerIdentityException("Player identity service is closed")
                );
            }
            try {
                return storage.transaction(profileScope, work);
            } catch (RuntimeException schedulingFailure) {
                return CompletableFuture.failedStage(schedulingFailure);
            }
        }
    }

    private long nextObservedAtMicros() {
        long wallClockMicros = JdbcPlayerIdentityRepository.toEpochMicros(clock.instant());
        return lastObservedAtMicros.updateAndGet(previous ->
                Math.max(wallClockMicros, Math.addExact(previous, 1))
        );
    }

    private void cacheIfOpen(PlayerProfile profile, long expectedGeneration) {
        synchronized (lifecycleLock) {
            if (!closed) {
                profileCache.putIfGenerationMatches(profile, expectedGeneration);
            }
        }
    }

    private static String validatePreferenceKey(String key) {
        if (key == null || !PREFERENCE_KEY.matcher(key).matches()) {
            throw new IllegalArgumentException(
                    "Preference keys must start with a lowercase ASCII letter and contain at most 64 safe characters"
            );
        }
        return key;
    }

    private static String validatePreferenceValue(String value) {
        if (value == null
                || value.codePointCount(0, value.length()) > MAX_PREFERENCE_VALUE_CODE_POINTS
                || value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Preference values must contain at most 1024 non-NUL characters");
        }
        return value;
    }

    private static Throwable unwrap(Throwable failure) {
        Throwable cause = failure;
        while ((cause instanceof java.util.concurrent.CompletionException
                || cause instanceof java.util.concurrent.ExecutionException)
                && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }
}
