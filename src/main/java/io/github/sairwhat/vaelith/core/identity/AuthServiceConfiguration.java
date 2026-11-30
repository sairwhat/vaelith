package io.github.sairwhat.vaelith.core.identity;

import java.time.Duration;
import java.util.Objects;

public record AuthServiceConfiguration(
        int maximumSessions,
        Duration sessionLifetime,
        Duration identityResolutionTimeout
) {
    private static final Duration MAXIMUM_SESSION_LIFETIME = Duration.ofDays(1);
    private static final Duration MAXIMUM_IDENTITY_RESOLUTION_TIMEOUT = Duration.ofMinutes(5);

    public AuthServiceConfiguration {
        Objects.requireNonNull(sessionLifetime, "sessionLifetime");
        Objects.requireNonNull(identityResolutionTimeout, "identityResolutionTimeout");
        if (maximumSessions < 1 || maximumSessions > 100_000) {
            throw new IllegalArgumentException("maximumSessions must be between 1 and 100000");
        }
        if (sessionLifetime.isZero()
                || sessionLifetime.isNegative()
                || sessionLifetime.compareTo(MAXIMUM_SESSION_LIFETIME) > 0) {
            throw new IllegalArgumentException("sessionLifetime must be positive and at most 24 hours");
        }
        try {
            sessionLifetime.toNanos();
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("sessionLifetime is too large", overflow);
        }
        if (identityResolutionTimeout.isZero()
                || identityResolutionTimeout.isNegative()
                || identityResolutionTimeout.compareTo(MAXIMUM_IDENTITY_RESOLUTION_TIMEOUT) > 0) {
            throw new IllegalArgumentException(
                    "identityResolutionTimeout must be positive and at most five minutes"
            );
        }
        try {
            identityResolutionTimeout.toNanos();
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("identityResolutionTimeout is too large", overflow);
        }
    }
}
