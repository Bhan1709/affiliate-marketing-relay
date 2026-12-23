package com.relay.click;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

public class VisitorKeyTest {
    private static final ClickProperties PROPERTIES =
            new ClickProperties("test-secret-that-is-at-least-32-bytes-long", Duration.ofMinutes(30));

    private final VisitorKey visitorKey = new VisitorKey(PROPERTIES);

    @Test
    void producesSixtyFourHexCharacters() {
        assertThat(visitorKey.from(null, "203.0.113.7", "Mozilla/5.0"))
                .matches("[0-9a-f]{64}");
    }

    @Test
    void sameInputsGiveTheSameKey() {
        assertThat(visitorKey.from(null, "203.0.113.7", "Mozilla/5.0"))
                .isEqualTo(visitorKey.from(null, "203.0.113.7", "Mozilla/5.0"));
    }

    @Test
    void differentVisitorsGiveDifferentKeys() {
        assertThat(visitorKey.from(null, "203.0.113.7", "Mozilla/5.0"))
                .isNotEqualTo(visitorKey.from(null, "198.51.100.9", "Mozilla/5.0"));
    }

    @Test
    void theCookieWinsOverTheAddress() {
        String first = visitorKey.from("profile-123", "203.0.113.7", "Mozilla/5.0");
        String second = visitorKey.from("profile-123", "198.51.100.9", "Safari");

        assertThat(first).isEqualTo(second);
    }

    @Test
    void anotherSecretGivesAnotherKey() {
        VisitorKey other = new VisitorKey(
                new ClickProperties("a-completely-different-secret-32-bytes", Duration.ofMinutes(30)));

        assertThat(other.from(null, "203.0.113.7", "Mozilla/5.0"))
                .isNotEqualTo(visitorKey.from(null, "203.0.113.7", "Mozilla/5.0"));
    }

    @Test
    void anEmptyRequestStillGetsAKeyAndIsNotMergedWithOthers() {
        String first = visitorKey.from(null, null, null);
        String second = visitorKey.from(null, null, null);

        assertThat(first).matches("[0-9a-f]{64}");
        assertThat(first).isNotEqualTo(second);
    }
}
