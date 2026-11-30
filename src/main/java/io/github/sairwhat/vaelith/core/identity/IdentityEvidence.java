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
    private final AuthenticationMethod authenticationMethod;
    private final AssuranceSource assuranceSource;
    private final boolean verified;

    private IdentityEvidence(
            UUID externalId,
            IdentityProvider provider,
            AuthenticationMethod authenticationMethod,
            AssuranceSource assuranceSource,
            boolean verified
    ) {
        this.externalId = Objects.requireNonNull(externalId, "externalId");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.authenticationMethod = Objects.requireNonNull(authenticationMethod, "authenticationMethod");
        this.assuranceSource = Objects.requireNonNull(assuranceSource, "assuranceSource");
        this.verified = verified;
        validateCombination();
    }

    static IdentityEvidence fromPaperSession(UUID externalId, boolean onlineMode) {
        if (onlineMode) {
            return new IdentityEvidence(
                    externalId,
                    IdentityProvider.MOJANG,
                    AuthenticationMethod.MOJANG_SESSION,
                    AssuranceSource.NATIVE_SERVER,
                    true
            );
        }
        return new IdentityEvidence(
                externalId,
                IdentityProvider.OFFLINE,
                AuthenticationMethod.NONE,
                AssuranceSource.UNVERIFIED_OFFLINE,
                false
        );
    }

    static IdentityEvidence fromVerifiedLogin(VerifiedLoginEvidence evidence) {
        Objects.requireNonNull(evidence, "evidence");
        return new IdentityEvidence(
                evidence.externalId(),
                IdentityProvider.MOJANG,
                evidence.authenticationMethod(),
                evidence.assuranceSource(),
                true
        );
    }

    public UUID externalId() {
        return externalId;
    }

    public IdentityProvider provider() {
        return provider;
    }

    public AuthenticationMethod authenticationMethod() {
        return authenticationMethod;
    }

    public AssuranceSource assuranceSource() {
        return assuranceSource;
    }

    public boolean verified() {
        return verified;
    }

    boolean sameIdentity(IdentityEvidence other) {
        return provider == other.provider
                && externalId.equals(other.externalId)
                && authenticationMethod == other.authenticationMethod
                && assuranceSource == other.assuranceSource
                && verified == other.verified;
    }

    private void validateCombination() {
        boolean valid = switch (provider) {
            case MOJANG -> authenticationMethod == AuthenticationMethod.MOJANG_SESSION
                    && (assuranceSource == AssuranceSource.NATIVE_SERVER
                    || assuranceSource == AssuranceSource.TRUSTED_VELOCITY)
                    && verified;
            case OFFLINE -> authenticationMethod == AuthenticationMethod.NONE
                    && assuranceSource == AssuranceSource.UNVERIFIED_OFFLINE
                    && !verified;
            case TRUSTED_PROXY -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("Identity provider, method, source and verification do not match");
        }
    }
}
