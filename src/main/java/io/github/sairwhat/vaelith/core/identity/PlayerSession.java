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
        VerificationProvenance provenance,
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
        Objects.requireNonNull(provenance, "provenance");
        username = PlayerName.validate(username);
        Objects.requireNonNull(connectedAt, "connectedAt");
        Objects.requireNonNull(profile, "profile");
        previousUsername = Objects.requireNonNull(previousUsername, "previousUsername")
                .map(PlayerName::validate);
        if (!playerId.equals(profile.id())) {
            throw new IllegalArgumentException("Session profile does not match its identity");
        }
        boolean valid = switch (provider) {
            case MOJANG -> provenance == VerificationProvenance.PAPER_ONLINE_MODE_AUTHENTICATED;
            case OFFLINE -> provenance == VerificationProvenance.OFFLINE_PROFILE_UNVERIFIED;
            case TRUSTED_PROXY -> provenance == VerificationProvenance.TRUSTED_PROXY_VERIFIED;
        };
        if (!valid) {
            throw new IllegalArgumentException("Session identity provider and provenance do not match");
        }
    }

    public boolean verified() {
        return provider != IdentityProvider.OFFLINE;
    }
}
