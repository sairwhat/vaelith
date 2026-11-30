package io.github.sairwhat.vaelith.core.identity;

public final class PlayerSessionSupersededException extends PlayerIdentityException {
    public PlayerSessionSupersededException() {
        super("Player identity session was superseded before it became active");
    }
}
