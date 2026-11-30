package io.github.sairwhat.vaelith.core.identity;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * Authentication contract only. Authentication does not grant authorization, and this
 * service is not wired into normal gameplay in Phase 4B.1.
 */
public interface AuthService extends AutoCloseable {
    CompletionStage<AuthSession> authenticate(
            AuthenticationRequest request,
            VerifiedLoginEvidence evidence
    );

    Optional<AuthSession> currentSession(UUID connectionId);

    boolean isCurrent(AuthSessionToken token);

    /**
     * Invalidates pending identity resolution or an active session for a disconnected
     * platform connection. This operation is non-blocking.
     */
    boolean disconnect(UUID connectionId);

    boolean endSession(AuthSessionToken token);

    boolean revokeSession(AuthSessionToken token);

    @Override
    void close();
}
