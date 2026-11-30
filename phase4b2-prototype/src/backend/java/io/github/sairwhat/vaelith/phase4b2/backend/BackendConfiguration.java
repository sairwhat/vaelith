package io.github.sairwhat.vaelith.phase4b2.backend;

import io.github.sairwhat.vaelith.phase4b2.AssertionKeyRing;
import io.github.sairwhat.vaelith.phase4b2.Challenge;
import io.github.sairwhat.vaelith.phase4b2.Scope;
import io.github.sairwhat.vaelith.phase4b2.StrictProperties;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class BackendConfiguration implements AutoCloseable {
    private static final Set<String> BASE_KEYS = Set.of(
            "proxy.id", "backend.id", "tenant-id", "network-id", "scope-kind", "scope-id",
            "key.count", "key.active-id", "max-pending", "challenge-ttl-ms"
    );
    private final String proxyId;
    private final String backendId;
    private final Scope scope;
    private final AssertionKeyRing keyRing;
    private final int maximumPending;
    private final long challengeTtlMillis;
    private final Set<String> keyIds;

    private BackendConfiguration(
            String proxyId,
            String backendId,
            Scope scope,
            AssertionKeyRing keyRing,
            int maximumPending,
            long challengeTtlMillis,
            Set<String> keyIds
    ) {
        this.proxyId = proxyId;
        this.backendId = backendId;
        this.scope = scope;
        this.keyRing = keyRing;
        this.maximumPending = maximumPending;
        this.challengeTtlMillis = challengeTtlMillis;
        this.keyIds = Set.copyOf(keyIds);
    }

    static BackendConfiguration load(Path dataDirectory, ClassLoader classLoader) throws IOException {
        Files.createDirectories(dataDirectory);
        Path configFile = dataDirectory.resolve("config.properties");
        if (Files.notExists(configFile)) {
            copyExample(classLoader, configFile);
            throw new IllegalArgumentException(
                    "Created a blank backend prototype config; set its backend-specific key before startup"
            );
        }
        StrictProperties properties = StrictProperties.read(configFile);
        int keyCount = properties.requireInt("key.count", 1, 8);
        Set<String> allowed = new HashSet<>(BASE_KEYS);
        for (int index = 0; index < keyCount; index++) {
            String prefix = "key." + index + ".";
            allowed.add(prefix + "id");
            allowed.add(prefix + "base64");
            allowed.add(prefix + "valid-until-ms");
        }
        properties.requireOnly(allowed);
        String proxyId = Challenge.identifier(properties.require("proxy.id"), "proxy id");
        String backendId = Challenge.identifier(properties.require("backend.id"), "backend id");
        Scope scope = new Scope(
                properties.require("tenant-id"),
                properties.require("network-id"),
                properties.require("scope-kind"),
                properties.require("scope-id")
        );
        String activeKeyId = Challenge.identifier(properties.require("key.active-id"), "active key id");
        int maximumPending = properties.requireInt("max-pending", 1, 4_096);
        long challengeTtlMillis = properties.requireLong(
                "challenge-ttl-ms", 1, io.github.sairwhat.vaelith.phase4b2.AssertionProtocol.MAX_CHALLENGE_LIFETIME_MILLIS
        );

        List<KeyEntry> keys = new ArrayList<>(keyCount);
        Set<String> ids = new HashSet<>();
        try {
            for (int index = 0; index < keyCount; index++) {
                String prefix = "key." + index + ".";
                String id = Challenge.identifier(properties.require(prefix + "id"), "key id");
                if (!ids.add(id)) {
                    throw new IllegalArgumentException("Prototype key ids must be unique");
                }
                long validUntil = properties.requireLong(prefix + "valid-until-ms", 0, Long.MAX_VALUE);
                byte[] key = properties.requireHmacKey(prefix + "base64");
                keys.add(new KeyEntry(id, key, validUntil));
                java.util.Arrays.fill(key, (byte) 0);
            }
            KeyEntry active = keys.stream()
                    .filter(key -> key.id.equals(activeKeyId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Active prototype key is missing"));
            if (active.validUntilMillis != Long.MAX_VALUE) {
                throw new IllegalArgumentException("Active prototype key must not expire");
            }
            AssertionKeyRing ring = new AssertionKeyRing(active.id, active.key);
            for (KeyEntry key : keys) {
                if (key != active) {
                    ring.addVerificationKey(key.id, key.key, key.validUntilMillis);
                }
            }
            keys.forEach(KeyEntry::destroy);
            return new BackendConfiguration(
                    proxyId,
                    backendId,
                    scope,
                    ring,
                    maximumPending,
                    challengeTtlMillis,
                    ids
            );
        } catch (RuntimeException failure) {
            keys.forEach(KeyEntry::destroy);
            throw failure;
        }
    }

    String proxyId() {
        return proxyId;
    }

    String backendId() {
        return backendId;
    }

    Scope scope() {
        return scope;
    }

    AssertionKeyRing keyRing() {
        return keyRing;
    }

    int maximumPending() {
        return maximumPending;
    }

    long challengeTtlMillis() {
        return challengeTtlMillis;
    }

    @Override
    public void close() {
        keyIds.forEach(keyRing::revoke);
    }

    private static void copyExample(ClassLoader classLoader, Path target) throws IOException {
        try (InputStream input = classLoader.getResourceAsStream("config.example.properties")) {
            if (input == null) {
                throw new IOException("Missing backend prototype config template");
            }
            Files.copy(input, target);
        }
    }

    private record KeyEntry(String id, byte[] key, long validUntilMillis) {
        private KeyEntry {
            key = key.clone();
        }

        private void destroy() {
            java.util.Arrays.fill(key, (byte) 0);
        }
    }
}
