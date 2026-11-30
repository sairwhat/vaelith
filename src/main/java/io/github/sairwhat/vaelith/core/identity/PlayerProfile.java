package io.github.sairwhat.vaelith.core.identity;

import java.time.Instant;
import java.util.Objects;

public record PlayerProfile(
        VaelithPlayerId id,
        String currentUsername,
        Instant firstSeenAt,
        Instant lastSeenAt
) {
    public PlayerProfile {
        Objects.requireNonNull(id, "id");
        currentUsername = PlayerName.validate(currentUsername);
        Objects.requireNonNull(firstSeenAt, "firstSeenAt");
        Objects.requireNonNull(lastSeenAt, "lastSeenAt");
        if (lastSeenAt.isBefore(firstSeenAt)) {
            throw new IllegalArgumentException("lastSeenAt must not be earlier than firstSeenAt");
        }
    }
}
