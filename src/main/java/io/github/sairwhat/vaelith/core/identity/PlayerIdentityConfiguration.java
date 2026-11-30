package io.github.sairwhat.vaelith.core.identity;

import io.github.sairwhat.vaelith.core.storage.StorageScope;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Objects;

public record PlayerIdentityConfiguration(
        StorageScope profileScope,
        int maximumOnlineSessions,
        int maximumCachedProfiles
) {
    private static final int MAX_ONLINE_SESSIONS = 100_000;
    private static final int MAX_CACHED_PROFILES = 100_000;

    public PlayerIdentityConfiguration {
        Objects.requireNonNull(profileScope, "profileScope");
        if (profileScope.level() != StorageScope.Level.GLOBAL) {
            throw new IllegalArgumentException("Player identity profiles must use network-global scope");
        }
        if (maximumOnlineSessions < 1 || maximumOnlineSessions > MAX_ONLINE_SESSIONS) {
            throw new IllegalArgumentException(
                    "identity.max-online-sessions must be between 1 and " + MAX_ONLINE_SESSIONS
            );
        }
        if (maximumCachedProfiles < 1 || maximumCachedProfiles > MAX_CACHED_PROFILES) {
            throw new IllegalArgumentException(
                    "identity.max-cached-profiles must be between 1 and " + MAX_CACHED_PROFILES
            );
        }
    }

    public static PlayerIdentityConfiguration from(ConfigurationSection root) {
        Objects.requireNonNull(root, "root");
        ConfigurationSection identity = root.getConfigurationSection("identity");
        if (identity == null) {
            throw new IllegalArgumentException("Missing required configuration section: identity");
        }
        String tenantId = readString(identity, "tenant-id");
        String networkId = readString(identity, "network-id");
        return new PlayerIdentityConfiguration(
                StorageScope.global(tenantId, networkId),
                readInteger(identity, "max-online-sessions"),
                readInteger(identity, "max-cached-profiles")
        );
    }

    private static String readString(ConfigurationSection section, String key) {
        Object raw = section.get(key);
        if (!(raw instanceof String value) || value.isBlank() || !value.equals(value.trim())) {
            throw new IllegalArgumentException("identity." + key + " must be a non-blank string");
        }
        return value;
    }

    private static int readInteger(ConfigurationSection section, String key) {
        Object raw = section.get(key);
        if (!(raw instanceof Byte || raw instanceof Short || raw instanceof Integer || raw instanceof Long)) {
            throw new IllegalArgumentException("identity." + key + " must be an integer");
        }
        long value = ((Number) raw).longValue();
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("identity." + key + " must be an integer");
        }
        return (int) value;
    }
}
