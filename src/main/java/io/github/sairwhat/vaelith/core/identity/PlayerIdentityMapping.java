package io.github.sairwhat.vaelith.core.identity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record PlayerIdentityMapping(
        IdentityProvider provider,
        VerificationProvenance provenance,
        UUID externalId,
        boolean verified,
        Instant firstSeenAt,
        Instant lastSeenAt
) {
    public PlayerIdentityMapping {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(provenance, "provenance");
        Objects.requireNonNull(externalId, "externalId");
        Objects.requireNonNull(firstSeenAt, "firstSeenAt");
        Objects.requireNonNull(lastSeenAt, "lastSeenAt");
        boolean valid = switch (provider) {
            case MOJANG -> provenance == VerificationProvenance.PAPER_ONLINE_MODE_AUTHENTICATED && verified;
            case OFFLINE -> provenance == VerificationProvenance.OFFLINE_PROFILE_UNVERIFIED && !verified;
            case TRUSTED_PROXY -> provenance == VerificationProvenance.TRUSTED_PROXY_VERIFIED && verified;
        };
        if (!valid || lastSeenAt.isBefore(firstSeenAt)) {
            throw new IllegalArgumentException("Invalid identity provider provenance or timestamps");
        }
    }
}
