package io.github.sairwhat.vaelith.core.identity;

/** Authentication lifecycle states; only ACTIVE represents an authenticated current session. */
public enum AuthState {
    CONNECTED_UNTRUSTED,
    EVIDENCE_VERIFIED,
    IDENTITY_RESOLVING,
    AUTHENTICATED,
    ACTIVE,
    DENIED,
    ENDED,
    REVOKED,
    EXPIRED
}
