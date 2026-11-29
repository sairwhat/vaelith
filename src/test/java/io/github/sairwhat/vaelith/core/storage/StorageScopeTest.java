package io.github.sairwhat.vaelith.core.storage;

import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StorageScopeTest {
    @Test
    void createsDistinctExactGlobalGroupAndLocalKeys() {
        StorageScope global = StorageScope.global("tenant-a", "network-a");
        StorageScope group = StorageScope.group("tenant-a", "network-a", "group-a");
        StorageScope local = StorageScope.local("tenant-a", "network-a", "group-a");

        assertEquals("global", global.scopeId());
        assertEquals(StorageScope.Level.GROUP, group.level());
        assertEquals(StorageScope.Level.LOCAL, local.level());
        assertEquals("group-a", local.scopeId());
    }

    @Test
    void rejectsUnsafeScopeIdentifiersAndNonCanonicalGlobalIds() {
        assertThrows(IllegalArgumentException.class,
                () -> StorageScope.local("tenant-a", "network-a", "x' OR 1=1 --"));
        assertThrows(IllegalArgumentException.class,
                () -> StorageScope.group("tenant-a", "network-a", ""));
        assertThrows(IllegalArgumentException.class,
                () -> new StorageScope(StorageScope.Level.GLOBAL, "tenant-a", "network-a", "network-a"));
    }

    @Test
    void bindsScopeAsFourJdbcParametersWithoutInterpolatingValues() throws Exception {
        RecordingPreparedStatement statement = new RecordingPreparedStatement();
        StorageScope scope = StorageScope.group("tenant-a", "network-a", "group-a");

        assertEquals("scope_type = ? AND tenant_id = ? AND network_id = ? AND scope_id = ?",
                scope.predicate().sql());
        assertEquals(5, scope.predicate().bind(statement.statement(), 1));
        assertEquals("GROUP", statement.values[1]);
        assertEquals("tenant-a", statement.values[2]);
        assertEquals("network-a", statement.values[3]);
        assertEquals("group-a", statement.values[4]);
    }

    /**
     * The binding contract is exercised against real databases in StorageIntegrationTest.
     * A dynamic proxy is not needed for this assertion; it is intentionally excluded here.
     */
    private static final class RecordingPreparedStatement {
        private final String[] values = new String[8];

        private PreparedStatement statement() {
            return (PreparedStatement) java.lang.reflect.Proxy.newProxyInstance(
                    PreparedStatement.class.getClassLoader(),
                    new Class<?>[]{PreparedStatement.class},
                    (proxy, method, args) -> {
                        if ("setString".equals(method.getName())) {
                            values[(Integer) args[0]] = (String) args[1];
                            return null;
                        }
                        if ("toString".equals(method.getName())) {
                            return "RecordingPreparedStatement";
                        }
                        throw new UnsupportedOperationException(method.getName());
                    }
            );
        }
    }
}
