package io.github.sairwhat.vaelith.phase4b2;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StrictPropertiesTest {
    @TempDir
    Path directory;

    @Test
    void readsValidatedValuesAndRequiresExactKnownKeys() throws Exception {
        Path file = directory.resolve("config.properties");
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) 42);
        Files.writeString(file, "id=valid-id\ncount=2\nenabled=true\nkey=" + Base64.getEncoder().encodeToString(key));
        StrictProperties properties = StrictProperties.read(file);
        properties.requireOnly(Set.of("id", "count", "enabled", "key"));
        assertEquals("valid-id", properties.require("id"));
        assertEquals(2, properties.requireInt("count", 1, 3));
        assertEquals(true, properties.requireBoolean("enabled"));
        assertArrayEquals(key, properties.requireHmacKey("key"));
    }

    @Test
    void rejectsDuplicateUnknownMalformedAndOutOfRangeEntries() throws Exception {
        Path file = directory.resolve("config.properties");
        Files.writeString(file, "id=first\nid=second\n");
        assertThrows(IllegalArgumentException.class, () -> StrictProperties.read(file));

        Files.writeString(file, "id=valid\nunknown=value\n");
        StrictProperties unknown = StrictProperties.read(file);
        assertThrows(IllegalArgumentException.class, () -> unknown.requireOnly(Set.of("id")));

        Files.writeString(file, "no-separator\n");
        assertThrows(IllegalArgumentException.class, () -> StrictProperties.read(file));

        Files.writeString(file, "count=4\n");
        assertThrows(
                IllegalArgumentException.class,
                () -> StrictProperties.read(file).requireInt("count", 1, 3)
        );
    }

    @Test
    void rejectsInvalidUtf8AndInvalidKeySize() throws Exception {
        Path file = directory.resolve("config.properties");
        Files.write(file, new byte[]{(byte) 0xc3, (byte) 0x28});
        assertThrows(Exception.class, () -> StrictProperties.read(file));

        Files.writeString(file, "key=" + Base64.getEncoder().encodeToString(new byte[31]));
        assertThrows(
                IllegalArgumentException.class,
                () -> StrictProperties.read(file).requireHmacKey("key")
        );
    }
}
