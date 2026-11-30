package io.github.sairwhat.vaelith.phase4b2.proxy;

import io.github.sairwhat.vaelith.phase4b2.Challenge;
import io.github.sairwhat.vaelith.phase4b2.Scope;
import io.github.sairwhat.vaelith.phase4b2.StrictProperties;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class ProxyConfiguration implements AutoCloseable {
    private static final Set<String> BASE_KEYS = Set.of("proxy.id", "backend.count");
    private final String issuer;
    private final Map<String, BackendProfile> byServerName;

    private ProxyConfiguration(String issuer, Map<String, BackendProfile> byServerName) {
        this.issuer = issuer;
        this.byServerName = Map.copyOf(byServerName);
    }

    static ProxyConfiguration load(Path dataDirectory, ClassLoader classLoader) throws IOException {
        Files.createDirectories(dataDirectory);
        Path configFile = dataDirectory.resolve("config.properties");
        if (Files.notExists(configFile)) {
            copyExample(classLoader, configFile);
            throw new IllegalArgumentException(
                    "Created a blank proxy prototype config; set its backend-specific key before startup"
            );
        }
        StrictProperties properties = StrictProperties.read(configFile);
        int backendCount = properties.requireInt("backend.count", 1, 16);
        Set<String> allowed = new HashSet<>(BASE_KEYS);
        for (int index = 0; index < backendCount; index++) {
            String prefix = "backend." + index + ".";
            allowed.addAll(Set.of(
                    prefix + "server-name",
                    prefix + "backend-id",
                    prefix + "tenant-id",
                    prefix + "network-id",
                    prefix + "scope-kind",
                    prefix + "scope-id",
                    prefix + "key-id",
                    prefix + "key-base64",
                    prefix + "premium-only"
            ));
        }
        properties.requireOnly(allowed);
        String issuer = Challenge.identifier(properties.require("proxy.id"), "proxy id");
        Map<String, BackendProfile> profiles = new HashMap<>();
        Set<String> backendIds = new HashSet<>();
        try {
            for (int index = 0; index < backendCount; index++) {
                String prefix = "backend." + index + ".";
                String serverName = Challenge.identifier(properties.require(prefix + "server-name"), "server name");
                String backendId = Challenge.identifier(properties.require(prefix + "backend-id"), "backend id");
                Scope scope = new Scope(
                        properties.require(prefix + "tenant-id"),
                        properties.require(prefix + "network-id"),
                        properties.require(prefix + "scope-kind"),
                        properties.require(prefix + "scope-id")
                );
                boolean premiumOnly = properties.requireBoolean(prefix + "premium-only");
                BackendProfile profile = new BackendProfile(
                        serverName,
                        backendId,
                        scope,
                        Challenge.identifier(properties.require(prefix + "key-id"), "key id"),
                        properties.requireHmacKey(prefix + "key-base64"),
                        premiumOnly
                );
                if (profiles.putIfAbsent(serverName, profile) != null || !backendIds.add(backendId)) {
                    profile.destroyKey();
                    throw new IllegalArgumentException("Prototype backend names and IDs must be unique");
                }
            }
            return new ProxyConfiguration(issuer, profiles);
        } catch (RuntimeException failure) {
            profiles.values().forEach(BackendProfile::destroyKey);
            throw failure;
        }
    }

    String issuer() {
        return issuer;
    }

    Map<String, BackendProfile> byServerName() {
        return byServerName;
    }

    @Override
    public void close() {
        byServerName.values().forEach(BackendProfile::destroyKey);
    }

    private static void copyExample(ClassLoader classLoader, Path target) throws IOException {
        try (InputStream input = classLoader.getResourceAsStream("config.example.properties")) {
            if (input == null) {
                throw new IOException("Missing proxy prototype config template");
            }
            Files.copy(input, target);
        }
    }

    static final class BackendProfile {
        private final String serverName;
        private final String backendId;
        private final Scope scope;
        private final String keyId;
        private final byte[] key;
        private final boolean premiumOnly;

        private BackendProfile(
                String serverName,
                String backendId,
                Scope scope,
                String keyId,
                byte[] key,
                boolean premiumOnly
        ) {
            this.serverName = serverName;
            this.backendId = backendId;
            this.scope = scope;
            this.keyId = keyId;
            this.key = key;
            this.premiumOnly = premiumOnly;
        }

        String serverName() {
            return serverName;
        }

        String backendId() {
            return backendId;
        }

        Scope scope() {
            return scope;
        }

        String keyId() {
            return keyId;
        }

        byte[] keyCopy() {
            return key.clone();
        }

        boolean premiumOnly() {
            return premiumOnly;
        }

        private void destroyKey() {
            java.util.Arrays.fill(key, (byte) 0);
        }
    }
}
