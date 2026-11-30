package io.github.sairwhat.vaelith.phase4b2;

import java.util.Objects;
import java.util.UUID;

/** Immutable backend-issued challenge. */
public final class Challenge {
    public static final int NONCE_LENGTH = 32;

    private final UUID challengeId;
    private final byte[] nonce;
    private final UUID connectionId;
    private final UUID subject;
    private final String backendId;
    private final Scope scope;
    private final long issuedAtMillis;
    private final long expiresAtMillis;

    public Challenge(
            UUID challengeId,
            byte[] nonce,
            UUID connectionId,
            UUID subject,
            String backendId,
            Scope scope,
            long issuedAtMillis,
            long expiresAtMillis
    ) {
        this.challengeId = Objects.requireNonNull(challengeId, "challengeId");
        Objects.requireNonNull(nonce, "nonce");
        if (nonce.length != NONCE_LENGTH) {
            throw new IllegalArgumentException("Challenge nonce must be 32 bytes");
        }
        this.nonce = nonce.clone();
        this.connectionId = Objects.requireNonNull(connectionId, "connectionId");
        this.subject = Objects.requireNonNull(subject, "subject");
        this.backendId = identifier(backendId, "backendId");
        this.scope = Objects.requireNonNull(scope, "scope");
        if (issuedAtMillis < 0 || expiresAtMillis <= issuedAtMillis) {
            throw new IllegalArgumentException("Challenge time range is invalid");
        }
        this.issuedAtMillis = issuedAtMillis;
        this.expiresAtMillis = expiresAtMillis;
    }

    public UUID challengeId() {
        return challengeId;
    }

    public byte[] nonce() {
        return nonce.clone();
    }

    public UUID connectionId() {
        return connectionId;
    }

    public UUID subject() {
        return subject;
    }

    public String backendId() {
        return backendId;
    }

    public Scope scope() {
        return scope;
    }

    public long issuedAtMillis() {
        return issuedAtMillis;
    }

    public long expiresAtMillis() {
        return expiresAtMillis;
    }

    public boolean hasSameBinding(Challenge other) {
        return other != null
                && challengeId.equals(other.challengeId)
                && java.security.MessageDigest.isEqual(nonce, other.nonce)
                && connectionId.equals(other.connectionId)
                && subject.equals(other.subject)
                && backendId.equals(other.backendId)
                && scope.equals(other.scope)
                && issuedAtMillis == other.issuedAtMillis
                && expiresAtMillis == other.expiresAtMillis;
    }

    public static String identifier(String value, String field) {
        Objects.requireNonNull(value, field);
        if (!value.matches("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")) {
            throw new IllegalArgumentException(field + " is invalid");
        }
        return value;
    }
}
