package io.github.sairwhat.vaelith.core.storage;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

final class SqliteDataSourceHandle implements AutoCloseable {
    private final DataSource dataSource;
    private final URLClassLoader classLoader;

    private SqliteDataSourceHandle(DataSource dataSource, URLClassLoader classLoader) {
        this.dataSource = dataSource;
        this.classLoader = classLoader;
    }

    static SqliteDataSourceHandle create(URL pluginCodeSource, String jdbcUrl) throws Exception {
        Objects.requireNonNull(pluginCodeSource, "pluginCodeSource");
        Objects.requireNonNull(jdbcUrl, "jdbcUrl");
        if (!"file".equalsIgnoreCase(pluginCodeSource.getProtocol())) {
            throw new StorageConfigurationException("The plugin SQLite driver cannot be isolated");
        }
        Path artifact = Path.of(pluginCodeSource.toURI());
        if (Files.isDirectory(artifact)) {
            // Gradle's test runtime loads the driver from its dependency classpath, not the plugin JAR.
            return null;
        }
        if (!Files.isRegularFile(artifact)) {
            throw new StorageConfigurationException("The plugin SQLite driver artifact is unavailable");
        }

        URLClassLoader isolatedLoader = new SqliteClassLoader(
                new URL[]{artifact.toUri().toURL()},
                SqliteDataSourceHandle.class.getClassLoader()
        );
        try {
            Class<?> type = Class.forName("org.sqlite.SQLiteDataSource", true, isolatedLoader);
            Object instance = type.getConstructor().newInstance();
            type.getMethod("setUrl", String.class).invoke(instance, jdbcUrl);
            return new SqliteDataSourceHandle((DataSource) instance, isolatedLoader);
        } catch (Exception | Error failure) {
            try {
                isolatedLoader.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    DataSource dataSource() {
        return dataSource;
    }

    @Override
    public void close() throws IOException {
        classLoader.close();
    }

    private static final class SqliteClassLoader extends URLClassLoader {
        private SqliteClassLoader(URL[] urls, ClassLoader parent) {
            super(urls, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("org.sqlite.")) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    loaded = findClass(name);
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }

        @Override
        public URL getResource(String name) {
            if (name.startsWith("org/sqlite/")
                    || name.startsWith("META-INF/maven/org.xerial/sqlite-jdbc/")) {
                URL bundledResource = findResource(name);
                if (bundledResource != null) {
                    return bundledResource;
                }
            }
            return super.getResource(name);
        }
    }
}
