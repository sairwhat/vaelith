package io.github.sairwhat.vaelith.phase4b2;

import java.util.Objects;
import java.util.regex.Pattern;

/** Exact tenant/network scope carried by a feasibility assertion. */
public record Scope(String tenantId, String networkId, String kind, String scopeId) {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}");

    public Scope {
        tenantId = identifier(tenantId, "tenantId");
        networkId = identifier(networkId, "networkId");
        kind = identifier(kind, "kind");
        scopeId = identifier(scopeId, "scopeId");
        if (!kind.equals("GLOBAL") && !kind.equals("GROUP") && !kind.equals("LOCAL")) {
            throw new IllegalArgumentException("Unsupported scope kind");
        }
        if (kind.equals("GLOBAL") && !scopeId.equals("global")) {
            throw new IllegalArgumentException("Global scope id must be 'global'");
        }
    }

    private static String identifier(String value, String field) {
        Objects.requireNonNull(value, field);
        if (!IDENTIFIER.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be a 1-128 character safe ASCII identifier");
        }
        return value;
    }
}
