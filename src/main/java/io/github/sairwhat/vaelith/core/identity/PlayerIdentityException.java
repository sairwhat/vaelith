package io.github.sairwhat.vaelith.core.identity;

public class PlayerIdentityException extends RuntimeException {
    public PlayerIdentityException(String message) {
        super(message);
    }

    public PlayerIdentityException(String message, Throwable cause) {
        super(message, cause);
    }
}
