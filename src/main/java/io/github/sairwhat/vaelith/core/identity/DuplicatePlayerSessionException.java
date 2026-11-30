package io.github.sairwhat.vaelith.core.identity;

public final class DuplicatePlayerSessionException extends PlayerIdentityException {
    public DuplicatePlayerSessionException() {
        super("This Vaelith player identity already has an active session on this server");
    }
}
