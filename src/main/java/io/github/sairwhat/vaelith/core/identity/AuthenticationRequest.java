package io.github.sairwhat.vaelith.core.identity;

import java.util.Objects;
import java.util.UUID;

/** Immutable identity/session context captured by a trusted platform adapter. */
public record AuthenticationRequest(
        UUID connectionId,
        UUID platformPlayerId,
        String username
) {
    public AuthenticationRequest {
        Objects.requireNonNull(connectionId, "connectionId");
        Objects.requireNonNull(platformPlayerId, "platformPlayerId");
        username = PlayerName.validate(username);
    }
}
