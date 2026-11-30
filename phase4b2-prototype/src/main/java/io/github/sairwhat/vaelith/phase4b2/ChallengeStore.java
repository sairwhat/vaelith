package io.github.sairwhat.vaelith.phase4b2;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Bounded, synchronized, single-use storage for backend-issued challenges. */
public final class ChallengeStore {
    private final int maximumPending;
    private final Map<UUID, Challenge> challenges = new HashMap<>();

    public ChallengeStore(int maximumPending) {
        if (maximumPending < 1 || maximumPending > 16_384) {
            throw new IllegalArgumentException("maximumPending must be between 1 and 16384");
        }
        this.maximumPending = maximumPending;
    }

    public synchronized boolean register(Challenge challenge, long nowMillis) {
        Objects.requireNonNull(challenge, "challenge");
        purgeExpired(nowMillis);
        if (challenge.expiresAtMillis() <= nowMillis
                || challenges.size() >= maximumPending
                || challenges.containsKey(challenge.challengeId())) {
            return false;
        }
        challenges.put(challenge.challengeId(), challenge);
        return true;
    }

    public synchronized boolean consume(Challenge expected, long nowMillis) {
        Objects.requireNonNull(expected, "expected");
        Challenge current = challenges.get(expected.challengeId());
        if (current == null || !current.hasSameBinding(expected) || current.expiresAtMillis() <= nowMillis) {
            if (current != null && current.expiresAtMillis() <= nowMillis) {
                challenges.remove(expected.challengeId());
            }
            return false;
        }
        challenges.remove(expected.challengeId());
        return true;
    }

    public synchronized void remove(UUID challengeId) {
        challenges.remove(Objects.requireNonNull(challengeId, "challengeId"));
    }

    public synchronized int size() {
        return challenges.size();
    }

    public synchronized void clear() {
        challenges.clear();
    }

    private void purgeExpired(long nowMillis) {
        challenges.values().removeIf(challenge -> challenge.expiresAtMillis() <= nowMillis);
    }
}
