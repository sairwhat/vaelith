package io.github.sairwhat.vaelith.core.storage;

import java.sql.Connection;
import java.util.Objects;

/**
 * A single JDBC transaction bound to one exact storage scope.
 *
 * <p>Storage callbacks are trusted in-process code and must use {@link #scopePredicate()} on
 * every scoped-table read or write. The connection is never available on a server tick thread.</p>
 */
public final class StorageTransaction {
    private final Connection connection;
    private final StorageScope scope;
    private boolean open = true;

    StorageTransaction(Connection connection, StorageScope scope) {
        this.connection = Objects.requireNonNull(connection, "connection");
        this.scope = Objects.requireNonNull(scope, "scope");
    }

    public Connection connection() {
        if (!open) {
            throw new IllegalStateException("The storage transaction is no longer active");
        }
        return connection;
    }

    public StorageScope scope() {
        return scope;
    }

    public ScopePredicate scopePredicate() {
        return scope.predicate();
    }

    void finish() {
        open = false;
    }
}
