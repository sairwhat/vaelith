package io.github.sairwhat.vaelith.core.identity;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public record PlayerSession(
        UUID sessionId,
        UUID platformPlayerId,
        VaelithPlayerId playerId,
        IdentityProvider provider,
        AuthenticationMethod authenticationMethod,
        AssuranceSource assuranceSource,
        String username,
        Instant connectedAt,
        PlayerProfile profile,
        boolean profileCreated,
        Optional<String> previousUsername
) {
    public PlayerSession {
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(platformPlayerId, "platformPlayerId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(authenticationMethod, "authenticationMethod");
        Objects.requireNonNull(assuranceSource, "assuranceSource");
        username = PlayerName.validate(username);
        Objects.requireNonNull(connectedAt, "connectedAt");
        Objects.requireNonNull(profile, "profile");
        previousUsername = Objects.requireNonNull(previousUsername, "previousUsername")
                .map(PlayerName::validate);
        if (!playerId.equals(profile.id())) {
            throw new IllegalArgumentException("Session profile does not match its identity");
        }
        boolean valid = switch (provider) {
            case MOJANG -> authenticationMethod == AuthenticationMethod.MOJANG_SESSION
                    && (assuranceSource == AssuranceSource.NATIVE_SERVER
                    || assuranceSource == AssuranceSource.TRUSTED_VELOCITY);
            case OFFLINE -> authenticationMethod == AuthenticationMethod.NONE
                    && assuranceSource == AssuranceSource.UNVERIFIED_OFFLINE;
            case TRUSTED_PROXY -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("Session identity provider, method and source do not match");
        }
    }

    public boolean verified() {
        return provider != IdentityProvider.OFFLINE;
    }
}
