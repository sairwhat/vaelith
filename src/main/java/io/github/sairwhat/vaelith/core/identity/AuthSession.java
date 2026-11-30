package io.github.sairwhat.vaelith.core.identity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Immutable authenticated session snapshot; construction is owned by AuthService. */
public final class AuthSession {
    private final AuthSessionToken token;
    private final UUID platformPlayerId;
    private final VaelithPlayerId playerId;
    private final IdentityProvider identityProvider;
    private final AuthenticationMethod authenticationMethod;
    private final AssuranceSource assuranceSource;
    private final Instant authenticatedAt;
    private final Instant expiresAt;

    AuthSession(
            AuthSessionToken token,
            UUID platformPlayerId,
            VaelithPlayerId playerId,
            IdentityProvider identityProvider,
            AuthenticationMethod authenticationMethod,
            AssuranceSource assuranceSource,
            Instant authenticatedAt,
            Instant expiresAt
    ) {
        this.token = Objects.requireNonNull(token, "token");
        this.platformPlayerId = Objects.requireNonNull(platformPlayerId, "platformPlayerId");
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.identityProvider = Objects.requireNonNull(identityProvider, "identityProvider");
        this.authenticationMethod = Objects.requireNonNull(authenticationMethod, "authenticationMethod");
        this.assuranceSource = Objects.requireNonNull(assuranceSource, "assuranceSource");
        this.authenticatedAt = Objects.requireNonNull(authenticatedAt, "authenticatedAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(authenticatedAt)
                || identityProvider != IdentityProvider.MOJANG
                || authenticationMethod != AuthenticationMethod.MOJANG_SESSION
                || (assuranceSource != AssuranceSource.NATIVE_SERVER
                && assuranceSource != AssuranceSource.TRUSTED_VELOCITY)) {
            throw new IllegalArgumentException("Invalid authenticated session contract");
        }
    }

    public AuthSessionToken token() {
        return token;
    }

    public UUID connectionId() {
        return token.connectionId();
    }

    public long generation() {
        return token.generation();
    }

    public UUID platformPlayerId() {
        return platformPlayerId;
    }

    public VaelithPlayerId playerId() {
        return playerId;
    }

    public IdentityProvider identityProvider() {
        return identityProvider;
    }

    public AuthenticationMethod authenticationMethod() {
        return authenticationMethod;
    }

    public AssuranceSource assuranceSource() {
        return assuranceSource;
    }

    public Instant authenticatedAt() {
        return authenticatedAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }
}
