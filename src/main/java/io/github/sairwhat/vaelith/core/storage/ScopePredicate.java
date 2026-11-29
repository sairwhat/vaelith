package io.github.sairwhat.vaelith.core.storage;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;

/**
 * A parameterized exact-scope predicate for the standard scope columns.
 *
 * <p>Column names are fixed and values are always bound parameters. This deliberately does
 * not implement cross-scope fallback; callers must request the exact authorized scope.</p>
 */
public final class ScopePredicate {
    private static final String SQL =
            "scope_type = ? AND tenant_id = ? AND network_id = ? AND scope_id = ?";

    private final StorageScope scope;

    ScopePredicate(StorageScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
    }

    public String sql() {
        return SQL;
    }

    public int bind(PreparedStatement statement, int firstParameter) throws SQLException {
        Objects.requireNonNull(statement, "statement");
        if (firstParameter < 1) {
            throw new IllegalArgumentException("firstParameter must be at least 1");
        }
        statement.setString(firstParameter, scope.level().name());
        statement.setString(firstParameter + 1, scope.tenantId());
        statement.setString(firstParameter + 2, scope.networkId());
        statement.setString(firstParameter + 3, scope.scopeId());
        return firstParameter + 4;
    }
}
