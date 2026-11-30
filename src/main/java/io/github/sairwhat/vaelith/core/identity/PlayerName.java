package io.github.sairwhat.vaelith.core.identity;

import java.util.regex.Pattern;

final class PlayerName {
    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private PlayerName() {
    }

    static String validate(String name) {
        if (name == null || !VALID_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Minecraft username must contain 1-16 ASCII letters, digits, or underscores");
        }
        return name;
    }
}
