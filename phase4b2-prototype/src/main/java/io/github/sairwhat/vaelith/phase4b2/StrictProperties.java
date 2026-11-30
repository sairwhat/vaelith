package io.github.sairwhat.vaelith.phase4b2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Small strict properties reader: duplicate, unknown, oversized, and malformed keys fail closed. */
public final class StrictProperties {
    private static final int MAX_FILE_BYTES = 32_768;
    private static final int MAX_LINE_LENGTH = 1_024;
    private final Map<String, String> values;

    private StrictProperties(Map<String, String> values) {
        this.values = Map.copyOf(values);
    }

    public static StrictProperties read(Path path) throws IOException {
        Objects.requireNonNull(path, "path");
        byte[] bytes = Files.readAllBytes(path);
        if (bytes.length > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Prototype configuration exceeds the size limit");
        }
        String text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString();
        Map<String, String> values = new LinkedHashMap<>();
        String[] lines = text.split("\\R", -1);
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            if (line.length() > MAX_LINE_LENGTH) {
                throw new IllegalArgumentException("Prototype configuration line exceeds the size limit");
            }
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int separator = trimmed.indexOf('=');
            if (separator <= 0) {
                throw new IllegalArgumentException("Prototype configuration contains a malformed line");
            }
            String key = trimmed.substring(0, separator).trim();
            String value = trimmed.substring(separator + 1).trim();
            if (!key.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}") || value.isEmpty()) {
                throw new IllegalArgumentException("Prototype configuration contains an invalid entry");
            }
            if (values.putIfAbsent(key, value) != null) {
                throw new IllegalArgumentException("Prototype configuration contains a duplicate key");
            }
        }
        return new StrictProperties(values);
    }

    public void requireOnly(Set<String> allowedKeys) {
        Objects.requireNonNull(allowedKeys, "allowedKeys");
        if (!allowedKeys.containsAll(values.keySet())) {
            throw new IllegalArgumentException("Prototype configuration contains an unknown key");
        }
    }

    public String require(String key) {
        String value = values.get(Objects.requireNonNull(key, "key"));
        if (value == null) {
            throw new IllegalArgumentException("Prototype configuration is missing a required value");
        }
        return value;
    }

    public int requireInt(String key, int minimum, int maximum) {
        String value = require(key);
        if (!value.matches("[0-9]{1,9}")) {
            throw new IllegalArgumentException("Prototype configuration integer is invalid");
        }
        int parsed = Integer.parseInt(value);
        if (parsed < minimum || parsed > maximum) {
            throw new IllegalArgumentException("Prototype configuration integer is out of range");
        }
        return parsed;
    }

    public long requireLong(String key, long minimum, long maximum) {
        String value = require(key);
        if (!value.matches("[0-9]{1,19}")) {
            throw new IllegalArgumentException("Prototype configuration integer is invalid");
        }
        long parsed;
        try {
            parsed = Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Prototype configuration integer is invalid");
        }
        if (parsed < minimum || parsed > maximum) {
            throw new IllegalArgumentException("Prototype configuration integer is out of range");
        }
        return parsed;
    }

    public boolean requireBoolean(String key) {
        return switch (require(key)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("Prototype configuration boolean is invalid");
        };
    }

    public byte[] requireHmacKey(String key) {
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(require(key));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Prototype HMAC key is not valid Base64");
        }
        if (decoded.length != 32) {
            java.util.Arrays.fill(decoded, (byte) 0);
            throw new IllegalArgumentException("Prototype HMAC key must decode to exactly 32 bytes");
        }
        return decoded;
    }
}
