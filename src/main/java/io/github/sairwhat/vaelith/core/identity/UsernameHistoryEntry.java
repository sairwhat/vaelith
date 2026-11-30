package io.github.sairwhat.vaelith.core.identity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record UsernameHistoryEntry(UUID observationId, String username, Instant observedAt) {
    public UsernameHistoryEntry {
        Objects.requireNonNull(observationId, "observationId");
        username = PlayerName.validate(username);
        Objects.requireNonNull(observedAt, "observedAt");
    }
}
