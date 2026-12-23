package com.relay.click;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
public class DedupeWindow {
    private final long seconds;

    public DedupeWindow(ClickProperties properties) {
        Duration window = properties.dedupeWindow();
        if (window == null || window.toSeconds() < 1) {
            throw new IllegalStateException(
                    "relay.click.dedupe-window must be at least one second, got " + window);
        }
        this.seconds = window.toSeconds();
    }

    /** Which fixed window a moment falls into. Same number means "the same visit". */
    public long bucketOf(Instant moment) {
        return Math.floorDiv(moment.getEpochSecond(), seconds);
    }
}
