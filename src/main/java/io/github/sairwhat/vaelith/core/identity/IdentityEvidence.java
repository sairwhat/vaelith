package io.github.sairwhat.vaelith.core.identity;

import java.util.Objects;
import java.util.UUID;

/**
 * A provider-scoped identity observation created by the platform adapter.
 *
 * <p>The public type has no public constructor or factory: plugin callers cannot turn an
 * arbitrary UUID or a forwarded profile into verified evidence.</p>
 */
public final class IdentityEvidence {
    private final UUID externalId;
    private final IdentityProvider provider;
    private final VerificationProvenance provenance;
    private final boolean verified;

    private IdentityEvidence(
            UUID externalId,
            IdentityProvider provider,
            VerificationProvenance provenance,
            boolean verified
    ) {
        this.externalId = Objects.requireNonNull(externalId, "externalId");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.provenance = Objects.requireNonNull(provenance, "provenance");
        this.verified = verified;
        validateCombination();
    }

    static IdentityEvidence fromPaperSession(UUID externalId, boolean onlineMode) {
        if (onlineMode) {
            return new IdentityEvidence(
                    externalId,
                    IdentityProvider.MOJANG,
                    VerificationProvenance.PAPER_ONLINE_MODE_AUTHENTICATED,
                    true
            );
        }
        return new IdentityEvidence(
                externalId,
                IdentityProvider.OFFLINE,
                VerificationProvenance.OFFLINE_PROFILE_UNVERIFIED,
                false
        );
    }

    public UUID externalId() {
        return externalId;
    }

    public IdentityProvider provider() {
        return provider;
    }

    public VerificationProvenance provenance() {
        return provenance;
    }

    public boolean verified() {
        return verified;
    }

    boolean sameIdentity(IdentityEvidence other) {
        return provider == other.provider
                && externalId.equals(other.externalId)
                && provenance == other.provenance
                && verified == other.verified;
    }

    private void validateCombination() {
        boolean valid = switch (provider) {
            case MOJANG -> provenance == VerificationProvenance.PAPER_ONLINE_MODE_AUTHENTICATED
                    && verified;
            case OFFLINE -> provenance == VerificationProvenance.OFFLINE_PROFILE_UNVERIFIED
                    && !verified;
            case TRUSTED_PROXY -> provenance == VerificationProvenance.TRUSTED_PROXY_VERIFIED && verified;
        };
        if (!valid) {
            throw new IllegalArgumentException("Identity provider and verification provenance do not match");
        }
    }
}
