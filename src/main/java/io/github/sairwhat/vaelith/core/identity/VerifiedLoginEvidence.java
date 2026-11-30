package io.github.sairwhat.vaelith.core.identity;

import java.util.Objects;
import java.util.UUID;

/**
 * Restricted proof that a platform adapter has completed Mojang-session verification.
 *
 * <p>Construction is intentionally package-private and exposes no caller-provided verified
 * flag. Native adapters may create evidence only after the native login contract succeeds;
 * a future Velocity adapter may create it only after validating the complete backend
 * assertion. This type is an internal trust boundary, not a sandbox against hostile code in
 * the same JVM.</p>
 */
public final class VerifiedLoginEvidence {
    private final UUID connectionId;
    private final UUID externalId;
    private final AuthenticationMethod authenticationMethod;
    private final AssuranceSource assuranceSource;

    private VerifiedLoginEvidence(
            UUID connectionId,
            UUID externalId,
            AuthenticationMethod authenticationMethod,
            AssuranceSource assuranceSource
    ) {
        this.connectionId = Objects.requireNonNull(connectionId, "connectionId");
        this.externalId = Objects.requireNonNull(externalId, "externalId");
        this.authenticationMethod = Objects.requireNonNull(authenticationMethod, "authenticationMethod");
        this.assuranceSource = Objects.requireNonNull(assuranceSource, "assuranceSource");
        if (authenticationMethod != AuthenticationMethod.MOJANG_SESSION
                || (assuranceSource != AssuranceSource.NATIVE_SERVER
                && assuranceSource != AssuranceSource.TRUSTED_VELOCITY)) {
            throw new IllegalArgumentException("Unsupported verified login evidence");
        }
    }

    static VerifiedLoginEvidence nativeServerMojangSession(UUID connectionId, UUID externalId) {
        return new VerifiedLoginEvidence(
                connectionId,
                externalId,
                AuthenticationMethod.MOJANG_SESSION,
                AssuranceSource.NATIVE_SERVER
        );
    }

    /**
     * Reserved for a verifier that has fully validated a Velocity assertion. No such
     * production verifier is installed in Phase 4B.1.
     */
    static VerifiedLoginEvidence trustedVelocityMojangSession(UUID connectionId, UUID externalId) {
        return new VerifiedLoginEvidence(
                connectionId,
                externalId,
                AuthenticationMethod.MOJANG_SESSION,
                AssuranceSource.TRUSTED_VELOCITY
        );
    }

    public UUID connectionId() {
        return connectionId;
    }

    public UUID externalId() {
        return externalId;
    }

    public AuthenticationMethod authenticationMethod() {
        return authenticationMethod;
    }

    public AssuranceSource assuranceSource() {
        return assuranceSource;
    }

    IdentityEvidence identityEvidence() {
        return IdentityEvidence.fromVerifiedLogin(this);
    }
}
