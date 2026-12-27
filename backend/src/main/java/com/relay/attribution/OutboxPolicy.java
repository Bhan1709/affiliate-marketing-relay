package com.relay.attribution;

import java.time.Duration;

/** How often failed outbox notes are retried before the worker gives up. */
public final class OutboxPolicy {

    public static final int MAX_ATTEMPTS = 5;

    private OutboxPolicy() {
    }

    /**
     * Delay after the given failed attempt (1-based): 2s, 8s, 30s, then 2 minutes.
     * After {@link #MAX_ATTEMPTS} failures there is no further retry.
     */
    public static Duration delayAfter(int failedAttempt) {
        return switch (failedAttempt) {
            case 1 -> Duration.ofSeconds(2);
            case 2 -> Duration.ofSeconds(8);
            case 3 -> Duration.ofSeconds(30);
            case 4 -> Duration.ofMinutes(2);
            default -> throw new IllegalArgumentException(
                    "No retry delay after " + failedAttempt + " attempts");
        };
    }
}
