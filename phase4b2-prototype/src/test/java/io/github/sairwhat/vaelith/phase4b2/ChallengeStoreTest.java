package io.github.sairwhat.vaelith.phase4b2;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChallengeStoreTest {
    @Test
    void capacityExpiryAndSingleUseAreEnforced() {
        ChallengeStore store = new ChallengeStore(1);
        Challenge first = challenge(1_000, 2_000);
        Challenge second = challenge(2_000, 3_000);

        assertTrue(store.register(first, 1_000));
        assertFalse(store.register(second, 1_000));
        assertFalse(store.consume(first, 2_000));
        assertTrue(store.register(second, 2_000));
        assertTrue(store.consume(second, 2_001));
        assertFalse(store.consume(second, 2_001));
        assertEquals(0, store.size());
    }

    @Test
    void concurrentResponseRaceCanConsumeOnlyOnce() throws Exception {
        int contenders = 24;
        Challenge challenge = challenge(1_000, 10_000);
        ChallengeStore store = new ChallengeStore(contenders);
        assertTrue(store.register(challenge, 1_000));
        CountDownLatch ready = new CountDownLatch(contenders);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(contenders);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int index = 0; index < contenders; index++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return store.consume(challenge, 2_000);
                }));
            }
            ready.await();
            start.countDown();
            int consumed = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    consumed++;
                }
            }
            assertEquals(1, consumed);
            assertEquals(0, store.size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void alteredBindingCannotConsumeOriginalChallenge() {
        Challenge original = challenge(1_000, 10_000);
        Challenge altered = new Challenge(
                original.challengeId(),
                original.nonce(),
                original.connectionId(),
                UUID.randomUUID(),
                original.backendId(),
                original.scope(),
                original.issuedAtMillis(),
                original.expiresAtMillis()
        );
        ChallengeStore store = new ChallengeStore(2);
        assertTrue(store.register(original, 1_000));
        assertFalse(store.consume(altered, 2_000));
        assertTrue(store.consume(original, 2_000));
    }

    private static Challenge challenge(long issuedAt, long expiresAt) {
        return new Challenge(
                UUID.randomUUID(), new byte[32], UUID.randomUUID(), UUID.randomUUID(), "leaf-a",
                new Scope("tenant-a", "network-a", "LOCAL", "leaf-a"), issuedAt, expiresAt
        );
    }
}
