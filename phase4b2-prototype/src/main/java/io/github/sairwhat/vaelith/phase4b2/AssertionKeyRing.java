package io.github.sairwhat.vaelith.phase4b2;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Backend-specific HMAC keys with bounded overlap during rotation and explicit revocation. */
public final class AssertionKeyRing {
    private final Map<String, Entry> entries = new HashMap<>();
    private String activeKeyId;

    public AssertionKeyRing(String keyId, byte[] key) {
        validateKeyId(keyId);
        validateKey(key);
        entries.put(keyId, new Entry(key, Long.MAX_VALUE));
        activeKeyId = keyId;
    }

    public synchronized String activeKeyId() {
        if (activeKeyId == null) {
            throw new IllegalStateException("No active assertion key");
        }
        return activeKeyId;
    }

    public synchronized byte[] activeKey() {
        return requireEntry(activeKeyId).key.clone();
    }

    public synchronized Optional<byte[]> keyForVerification(String keyId, long nowMillis) {
        Entry entry = entries.get(keyId);
        if (entry == null || entry.validUntilMillis < nowMillis) {
            return Optional.empty();
        }
        return Optional.of(entry.key.clone());
    }

    /** Adds a non-active key for a bounded overlap during a backend-side key rotation. */
    public synchronized void addVerificationKey(String keyId, byte[] key, long validUntilMillis) {
        validateKeyId(keyId);
        validateKey(key);
        if (validUntilMillis < 0 || entries.containsKey(keyId)) {
            throw new IllegalArgumentException("Verification key metadata is invalid");
        }
        entries.put(keyId, new Entry(key, validUntilMillis));
    }

    /**
     * Makes {@code newKeyId} active and keeps the former active key valid only through
     * {@code oldKeyValidUntilMillis}. Each backend owns its own ring.
     */
    public synchronized void rotate(String newKeyId, byte[] newKey, long oldKeyValidUntilMillis) {
        validateKeyId(newKeyId);
        validateKey(newKey);
        if (newKeyId.equals(activeKeyId) || entries.containsKey(newKeyId)) {
            throw new IllegalArgumentException("Assertion key id must be new");
        }
        Entry oldActive = requireEntry(activeKeyId);
        oldActive.validUntilMillis = oldKeyValidUntilMillis;
        entries.put(newKeyId, new Entry(newKey, Long.MAX_VALUE));
        activeKeyId = newKeyId;
    }

    public synchronized void revoke(String keyId) {
        Entry removed = entries.remove(Objects.requireNonNull(keyId, "keyId"));
        if (removed == null) {
            return;
        }
        Arrays.fill(removed.key, (byte) 0);
        if (keyId.equals(activeKeyId)) {
            activeKeyId = null;
        }
    }

    private Entry requireEntry(String keyId) {
        Entry entry = entries.get(keyId);
        if (entry == null) {
            throw new IllegalStateException("Assertion key is unavailable");
        }
        return entry;
    }

    private static void validateKeyId(String keyId) {
        Objects.requireNonNull(keyId, "keyId");
        if (!keyId.matches("[A-Za-z0-9][A-Za-z0-9._:-]{0,63}")) {
            throw new IllegalArgumentException("Assertion key id is invalid");
        }
    }

    private static void validateKey(byte[] key) {
        Objects.requireNonNull(key, "key");
        if (key.length != 32) {
            throw new IllegalArgumentException("Assertion HMAC keys must be exactly 32 bytes");
        }
    }

    private static final class Entry {
        private final byte[] key;
        private long validUntilMillis;

        private Entry(byte[] key, long validUntilMillis) {
            this.key = key.clone();
            this.validUntilMillis = validUntilMillis;
        }
    }
}
