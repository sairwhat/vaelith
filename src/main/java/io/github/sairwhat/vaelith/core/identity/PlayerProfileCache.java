package io.github.sairwhat.vaelith.core.identity;

import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;

final class PlayerProfileCache {
    private final Object lock = new Object();
    private final int maximumEntries;
    private final long ttlNanos;
    private final LongSupplier nanoTime;
    private final LinkedHashMap<VaelithPlayerId, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);
    private long generation;

    PlayerProfileCache(int maximumEntries, long ttlNanos, LongSupplier nanoTime) {
        if (maximumEntries < 1) {
            throw new IllegalArgumentException("maximumEntries must be positive");
        }
        if (ttlNanos < 1) {
            throw new IllegalArgumentException("ttlNanos must be positive");
        }
        this.maximumEntries = maximumEntries;
        this.ttlNanos = ttlNanos;
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    Optional<PlayerProfile> get(VaelithPlayerId id) {
        Objects.requireNonNull(id, "id");
        synchronized (lock) {
            Entry entry = entries.get(id);
            if (entry == null) {
                return Optional.empty();
            }
            if (nanoTime.getAsLong() - entry.cachedAtNanos() >= ttlNanos) {
                entries.remove(id);
                return Optional.empty();
            }
            return Optional.of(entry.profile());
        }
    }

    long generation() {
        synchronized (lock) {
            return generation;
        }
    }

    void put(PlayerProfile profile) {
        Objects.requireNonNull(profile, "profile");
        synchronized (lock) {
            putLocked(profile);
        }
    }

    void putIfGenerationMatches(PlayerProfile profile, long expectedGeneration) {
        Objects.requireNonNull(profile, "profile");
        synchronized (lock) {
            if (generation == expectedGeneration) {
                putLocked(profile);
            }
        }
    }

    void invalidate(VaelithPlayerId id) {
        Objects.requireNonNull(id, "id");
        synchronized (lock) {
            generation++;
            entries.remove(id);
        }
    }

    void clear() {
        synchronized (lock) {
            generation++;
            entries.clear();
        }
    }

    int size() {
        synchronized (lock) {
            return entries.size();
        }
    }

    private void putLocked(PlayerProfile profile) {
        Entry previous = entries.get(profile.id());
        if (previous != null && previous.profile().lastSeenAt().isAfter(profile.lastSeenAt())) {
            return;
        }
        entries.put(profile.id(), new Entry(profile, nanoTime.getAsLong()));
        while (entries.size() > maximumEntries) {
            entries.remove(entries.keySet().iterator().next());
        }
    }

    private record Entry(PlayerProfile profile, long cachedAtNanos) {
    }
}
