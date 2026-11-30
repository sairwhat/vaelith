package io.github.sairwhat.vaelith.core.storage;

import org.junit.jupiter.api.Test;

import java.net.URL;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

    @Test
    void isolatedDriverCanBeRepeatedlyOpenedClosedAndUsedConcurrently() throws Exception {
        URL driverArtifact = Class.forName("org.sqlite.JDBC")
                .getProtectionDomain()
                .getCodeSource()
                .getLocation();

        for (int cycle = 0; cycle < 20; cycle++) {
            assertEquals("3.54.1", querySqliteVersion(driverArtifact));
        }

        ExecutorService callers = Executors.newFixedThreadPool(4);
        try {
            List<Callable<String>> concurrentUses = new ArrayList<>();
            for (int index = 0; index < 12; index++) {
                concurrentUses.add(() -> querySqliteVersion(driverArtifact));
            }
            List<Future<String>> results = callers.invokeAll(concurrentUses);
            for (Future<String> result : results) {
                assertEquals("3.54.1", result.get(10, TimeUnit.SECONDS));
            }
        } finally {
            callers.shutdownNow();
            assertTrue(callers.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private static String querySqliteVersion(URL driverArtifact) throws Exception {
        try (SqliteDataSourceHandle isolated = SqliteDataSourceHandle.create(
                driverArtifact,
                "jdbc:sqlite::memory:"
        ); Connection connection = isolated.dataSource().getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT sqlite_version()")) {
            assertTrue(isolated.dataSource().getClass().getClassLoader() != Class.forName("org.sqlite.JDBC")
                    .getClassLoader());
            result.next();
            return result.getString(1);
        }
    }
}
