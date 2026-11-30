package io.github.sairwhat.vaelith.core.identity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class PlayerSessionRegistry {
    private final Object lock = new Object();
    private final int maximumSessions;
    private final Map<UUID, Entry> byPlatformPlayer = new HashMap<>();
    private final Map<VaelithPlayerId, Entry> byVaelithPlayer = new HashMap<>();
    private boolean closed;

    PlayerSessionRegistry(int maximumSessions) {
        if (maximumSessions < 1) {
            throw new IllegalArgumentException("maximumSessions must be positive");
        }
        this.maximumSessions = maximumSessions;
    }

    Begin begin(UUID platformPlayerId, IdentityEvidence evidence, String username) {
        Objects.requireNonNull(platformPlayerId, "platformPlayerId");
        Objects.requireNonNull(evidence, "evidence");
        String checkedUsername = PlayerName.validate(username);
        Entry superseded;
        Entry entry;
        boolean start;
        synchronized (lock) {
            if (closed) {
                throw new PlayerIdentityException("Player identity service is closed");
            }
            Entry current = byPlatformPlayer.get(platformPlayerId);
            if (current != null
                    && current.evidence.sameIdentity(evidence)
                    && current.username.equals(checkedUsername)) {
                return new Begin(current, false);
            }

            superseded = current;
            if (superseded != null) {
                remove(superseded);
            }
            if (byPlatformPlayer.size() >= maximumSessions) {
                throw new PlayerIdentityException("Maximum online identity sessions reached");
            }
            entry = new Entry(platformPlayerId, UUID.randomUUID(), evidence, checkedUsername);
            byPlatformPlayer.put(platformPlayerId, entry);
            start = true;
        }
        if (superseded != null) {
            superseded.completion.completeExceptionally(new PlayerSessionSupersededException());
        }
        return new Begin(entry, start);
    }

    Activation activate(Entry entry, PlayerSession session) {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(session, "session");
        synchronized (lock) {
            if (closed || byPlatformPlayer.get(entry.platformPlayerId) != entry || entry.state != State.LOADING) {
                return Activation.SUPERSEDED;
            }
            Entry duplicate = byVaelithPlayer.get(session.playerId());
            if (duplicate != null && duplicate != entry) {
                return Activation.DUPLICATE_IDENTITY;
            }
            entry.session = session;
            entry.state = State.ACTIVE;
            byVaelithPlayer.put(session.playerId(), entry);
            return Activation.ACTIVATED;
        }
    }

    void fail(Entry entry, Throwable failure) {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(failure, "failure");
        synchronized (lock) {
            if (byPlatformPlayer.get(entry.platformPlayerId) == entry) {
                remove(entry);
            }
            entry.state = State.CLOSED;
        }
        entry.completion.completeExceptionally(failure);
    }

    Optional<PlayerSession> disconnect(UUID platformPlayerId) {
        Objects.requireNonNull(platformPlayerId, "platformPlayerId");
        Entry entry;
        synchronized (lock) {
            entry = byPlatformPlayer.remove(platformPlayerId);
            if (entry == null) {
                return Optional.empty();
            }
            removeActiveIndex(entry);
            entry.state = State.CLOSED;
        }
        if (entry.session == null) {
            entry.completion.completeExceptionally(new PlayerSessionSupersededException());
        }
        return Optional.ofNullable(entry.session);
    }

    Optional<PlayerSession> disconnect(PlayerSession session) {
        Objects.requireNonNull(session, "session");
        synchronized (lock) {
            Entry entry = byPlatformPlayer.get(session.platformPlayerId());
            if (entry == null
                    || entry.session == null
                    || !entry.session.sessionId().equals(session.sessionId())) {
                return Optional.empty();
            }
            byPlatformPlayer.remove(entry.platformPlayerId);
            removeActiveIndex(entry);
            entry.state = State.CLOSED;
            return Optional.of(entry.session);
        }
    }

    boolean isCurrent(PlayerSession session) {
        Objects.requireNonNull(session, "session");
        synchronized (lock) {
            Entry entry = byPlatformPlayer.get(session.platformPlayerId());
            return !closed
                    && entry != null
                    && entry.state == State.ACTIVE
                    && entry.session != null
                    && entry.session.sessionId().equals(session.sessionId());
        }
    }

    Optional<PlayerSession> onlineSession(UUID platformPlayerId) {
        Objects.requireNonNull(platformPlayerId, "platformPlayerId");
        synchronized (lock) {
            Entry entry = byPlatformPlayer.get(platformPlayerId);
            return entry == null ? Optional.empty() : Optional.ofNullable(entry.session);
        }
    }

    Optional<PlayerSession> onlineSession(VaelithPlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        synchronized (lock) {
            Entry entry = byVaelithPlayer.get(playerId);
            return entry == null ? Optional.empty() : Optional.ofNullable(entry.session);
        }
    }

    void close() {
        List<Entry> pending;
        synchronized (lock) {
            if (closed) {
                return;
            }
            closed = true;
            pending = new ArrayList<>(byPlatformPlayer.values());
            byPlatformPlayer.clear();
            byVaelithPlayer.clear();
            pending.forEach(entry -> entry.state = State.CLOSED);
        }
        PlayerIdentityException shutdown = new PlayerIdentityException("Player identity service closed");
        pending.forEach(entry -> entry.completion.completeExceptionally(shutdown));
    }

    private void remove(Entry entry) {
        byPlatformPlayer.remove(entry.platformPlayerId, entry);
        removeActiveIndex(entry);
        entry.state = State.CLOSED;
    }

    private void removeActiveIndex(Entry entry) {
        if (entry.session != null) {
            byVaelithPlayer.remove(entry.session.playerId(), entry);
        }
    }

    record Begin(Entry entry, boolean start) {
        CompletableFuture<PlayerSession> completion() {
            return entry.completion;
        }
    }

    static final class Entry {
        private final UUID platformPlayerId;
        private final UUID sessionId;
        private final IdentityEvidence evidence;
        private final String username;
        private final CompletableFuture<PlayerSession> completion = new CompletableFuture<>();
        private State state = State.LOADING;
        private PlayerSession session;

        private Entry(UUID platformPlayerId, UUID sessionId, IdentityEvidence evidence, String username) {
            this.platformPlayerId = platformPlayerId;
            this.sessionId = sessionId;
            this.evidence = evidence;
            this.username = username;
        }

        UUID platformPlayerId() {
            return platformPlayerId;
        }

        UUID sessionId() {
            return sessionId;
        }

        IdentityEvidence evidence() {
            return evidence;
        }

        String username() {
            return username;
        }
    }

    enum Activation {
        ACTIVATED,
        SUPERSEDED,
        DUPLICATE_IDENTITY
    }

    private enum State {
        LOADING,
        ACTIVE,
        CLOSED
    }
}
