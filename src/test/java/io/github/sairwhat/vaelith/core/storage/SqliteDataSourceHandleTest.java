package io.github.sairwhat.vaelith.core.storage;

import org.junit.jupiter.api.Test;

import java.net.URL;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SqliteDataSourceHandleTest {
    @Test
    void isolatesThePinnedDriverAndItsNativeLibraryFromTheParentClassLoader() throws Exception {
        Class<?> parentDriver = Class.forName("org.sqlite.JDBC");
        URL driverArtifact = parentDriver.getProtectionDomain().getCodeSource().getLocation();

        try (SqliteDataSourceHandle isolated = SqliteDataSourceHandle.create(
                driverArtifact,
                "jdbc:sqlite::memory:"
        )) {
            assertTrue(isolated != null);
            assertTrue(isolated.dataSource().getClass().getClassLoader() != parentDriver.getClassLoader());
            assertSame(
                    Connection.class,
                    isolated.dataSource().getClass().getMethod("getConnection").getReturnType()
            );
            try (Connection connection = isolated.dataSource().getConnection();
                 Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT sqlite_version()")) {
                result.next();
                assertEquals("3.54.1", result.getString(1));
            }
        }
    }
}
