package io.github.sairwhat.vaelith.core.identity;

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable Vaelith-owned player identifier. It is generated independently from Minecraft names
 * and provider-specific identifiers.
 */
public record VaelithPlayerId(UUID value) {
    public VaelithPlayerId {
        Objects.requireNonNull(value, "value");
    }

    static VaelithPlayerId random() {
        return new VaelithPlayerId(UUID.randomUUID());
    }
}
