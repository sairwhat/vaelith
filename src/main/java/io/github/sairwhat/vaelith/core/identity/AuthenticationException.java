package io.github.sairwhat.vaelith.core.identity;

import java.util.Objects;

public final class AuthenticationException extends RuntimeException {
    private final AuthFailureReason reason;

    AuthenticationException(AuthFailureReason reason) {
        super("Authentication did not complete: " + Objects.requireNonNull(reason, "reason"));
        this.reason = reason;
    }

    public AuthFailureReason reason() {
        return reason;
    }
}
