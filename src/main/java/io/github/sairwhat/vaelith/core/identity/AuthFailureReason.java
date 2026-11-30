package io.github.sairwhat.vaelith.core.identity;

/** Safe, non-sensitive failure categories returned to trusted authentication callers. */
public enum AuthFailureReason {
    INVALID_EVIDENCE,
    CAPACITY,
    IDENTITY_UNAVAILABLE,
    TIMEOUT,
    SUPERSEDED,
    DISCONNECTED,
    SCHEDULER_UNAVAILABLE,
    SHUTDOWN
}
