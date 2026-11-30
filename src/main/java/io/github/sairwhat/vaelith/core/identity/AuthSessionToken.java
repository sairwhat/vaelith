package io.github.sairwhat.vaelith.core.identity;

import java.util.Objects;
import java.util.UUID;

/**
 * Opaque, process-local generation token. Its constructor is not public; callers must retain
 * the token returned by AuthService and revalidate it before any side effect.
 */
public final class AuthSessionToken {
    private final UUID sessionId;
    private final UUID connectionId;
    private final long generation;

    AuthSessionToken(UUID sessionId, UUID connectionId, long generation) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.connectionId = Objects.requireNonNull(connectionId, "connectionId");
        if (generation < 1) {
            throw new IllegalArgumentException("generation must be positive");
        }
        this.generation = generation;
    }

    public UUID sessionId() {
        return sessionId;
    }

    public UUID connectionId() {
        return connectionId;
    }

    public long generation() {
        return generation;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AuthSessionToken token
                && generation == token.generation
                && sessionId.equals(token.sessionId)
                && connectionId.equals(token.connectionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sessionId, connectionId, generation);
    }
}
