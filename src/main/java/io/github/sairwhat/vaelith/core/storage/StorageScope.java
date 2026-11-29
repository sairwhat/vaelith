package io.github.sairwhat.vaelith.core.storage;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A stable, exact Global, Group, or Local storage boundary.
 *
 * <p>Tenant and network identifiers are always part of the key. Group and server membership
 * authorization is intentionally performed by the owning domain service, not inferred here.</p>
 */
public record StorageScope(Level level, String tenantId, String networkId, String scopeId) {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}");

    public StorageScope {
        Objects.requireNonNull(level, "level");
        tenantId = validateIdentifier(tenantId, "tenantId");
        networkId = validateIdentifier(networkId, "networkId");
        scopeId = validateIdentifier(scopeId, "scopeId");
        if (level == Level.GLOBAL && !"global".equals(scopeId)) {
            throw new IllegalArgumentException("Global scopeId must be 'global'");
        }
    }

    public static StorageScope global(String tenantId, String networkId) {
        return new StorageScope(Level.GLOBAL, tenantId, networkId, "global");
    }

    public static StorageScope group(String tenantId, String networkId, String groupId) {
        return new StorageScope(Level.GROUP, tenantId, networkId, groupId);
    }

    public static StorageScope local(String tenantId, String networkId, String serverId) {
        return new StorageScope(Level.LOCAL, tenantId, networkId, serverId);
    }

    public ScopePredicate predicate() {
        return new ScopePredicate(this);
    }

    private static String validateIdentifier(String value, String field) {
        Objects.requireNonNull(value, field);
        if (!IDENTIFIER.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be 1-128 safe ASCII identifier characters");
        }
        return value;
    }

    public enum Level {
        GLOBAL,
        GROUP,
        LOCAL
    }
}
