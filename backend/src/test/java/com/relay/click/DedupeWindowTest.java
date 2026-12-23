package com.relay.click;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

public class DedupeWindowTest {
    private static final ClickProperties PROPERTIES =
            new ClickProperties("test-secret-that-is-at-least-32-bytes-long", Duration.ofMinutes(30));

    private final DedupeWindow window = new DedupeWindow(PROPERTIES);

    @Test
    void clicksInsideOneWindowShareABucket() {
        assertThat(window.bucketOf(Instant.parse("2026-01-01T12:10:00Z")))
                .isEqualTo(window.bucketOf(Instant.parse("2026-01-01T12:25:00Z")));
    }

    @Test
    void clicksOnOppositeSidesOfABoundaryDoNot() {
        assertThat(window.bucketOf(Instant.parse("2026-01-01T12:29:59Z")))
                .isNotEqualTo(window.bucketOf(Instant.parse("2026-01-01T12:30:00Z")));
    }

    @Test
    void bucketsStartOnTheHalfHour() {
        assertThat(window.bucketOf(Instant.parse("2026-01-01T12:00:00Z")))
                .isEqualTo(window.bucketOf(Instant.parse("2026-01-01T12:29:59Z")));
    }

    @Test
    void rejectsAWindowShorterThanOneSecond() {
        ClickProperties tooShort = new ClickProperties(
                "test-secret-that-is-at-least-32-bytes-long", Duration.ofMillis(500));

        assertThatThrownBy(() -> new DedupeWindow(tooShort))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dedupe-window");
    }
}
