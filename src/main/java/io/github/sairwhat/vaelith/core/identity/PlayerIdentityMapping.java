package io.github.sairwhat.vaelith.core.identity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record PlayerIdentityMapping(
        IdentityProvider provider,
        AuthenticationMethod authenticationMethod,
        AssuranceSource assuranceSource,
        UUID externalId,
        boolean verified,
        Instant firstSeenAt,
        Instant lastSeenAt
) {
    public PlayerIdentityMapping {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(authenticationMethod, "authenticationMethod");
        Objects.requireNonNull(assuranceSource, "assuranceSource");
        Objects.requireNonNull(externalId, "externalId");
        Objects.requireNonNull(firstSeenAt, "firstSeenAt");
        Objects.requireNonNull(lastSeenAt, "lastSeenAt");
        boolean valid = switch (provider) {
            case MOJANG -> authenticationMethod == AuthenticationMethod.MOJANG_SESSION
                    && (assuranceSource == AssuranceSource.NATIVE_SERVER
                    || assuranceSource == AssuranceSource.TRUSTED_VELOCITY)
                    && verified;
            case OFFLINE -> authenticationMethod == AuthenticationMethod.NONE
                    && assuranceSource == AssuranceSource.UNVERIFIED_OFFLINE
                    && !verified;
            // Legacy rows retain their persisted V1 verified bit, but are not current proof.
            case TRUSTED_PROXY -> authenticationMethod == AuthenticationMethod.NONE
                    && assuranceSource == AssuranceSource.LEGACY_TRUSTED_PROXY
                    && !verified;
        };
        if (!valid || lastSeenAt.isBefore(firstSeenAt)) {
            throw new IllegalArgumentException("Invalid identity provider evidence or timestamps");
        }
    }
}
