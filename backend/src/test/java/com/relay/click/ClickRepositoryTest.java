package com.relay.click;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.relay.MySqlTest;

@SpringBootTest
public class ClickRepositoryTest extends MySqlTest {
    private static final Instant WHEN = Instant.parse("2026-01-01T12:10:00Z");
    private static final long BUCKET = Math.floorDiv(WHEN.getEpochSecond(), 1800);

    @Autowired
    private ClickRepository repository;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void deleteClicks() {
        jdbc.sql("DELETE FROM click").update();
    }

    @Test
    void recordsANewClick() {
        String id = repository.insertOrReuse(click(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3", "visitor-1", 1, BUCKET));

        assertThat(id).isEqualTo("01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3");
        assertThat(clickCount()).isEqualTo(1);
    }

    @Test
    void reusesTheClickIdWithinTheSameWindow() {
        String first = repository.insertOrReuse(click(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3", "visitor-1", 1, BUCKET));
        String second = repository.insertOrReuse(click(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2Y.z9y8x7", "visitor-1", 1, BUCKET));

        assertThat(second).isEqualTo(first);
        assertThat(clickCount()).isEqualTo(1);
    }

    @Test
    void recordsANewClickInTheNextWindow() {
        String first = repository.insertOrReuse(click(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3", "visitor-1", 1, BUCKET));
        String second = repository.insertOrReuse(click(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2Y.z9y8x7", "visitor-1", 1, BUCKET + 1));

        assertThat(second).isNotEqualTo(first);
        assertThat(clickCount()).isEqualTo(2);
    }

    @Test
    void recordsTheSameVisitorForADifferentPartner() {
        String first = repository.insertOrReuse(click(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3", "visitor-1", 1, BUCKET));
        String second = repository.insertOrReuse(click(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2Y.z9y8x7", "visitor-1", 2, BUCKET));

        assertThat(second).isNotEqualTo(first);
        assertThat(clickCount()).isEqualTo(2);
    }

    @Test
    void storesTheOccurrenceTimeInUtc() {
        repository.insertOrReuse(click(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3", "visitor-1", 1, BUCKET));

        LocalDateTime stored = jdbc.sql("SELECT occurred_at FROM click")
                .query(LocalDateTime.class)
                .single();

        assertThat(stored).isEqualTo(LocalDateTime.of(2026, 1, 1, 12, 10));
    }

    private static NewClick click(String clickId, String visitorKey, long partnerId, long bucket) {
        return new NewClick(clickId, 1, partnerId, 1, visitorKey,
                "https://example.com/jackets/alpine", "https://blog.test/post", "Mozilla/5.0",
                bucket, WHEN);
    }

    private long clickCount() {
        return jdbc.sql("SELECT COUNT(*) FROM click").query(Long.class).single();
    }
}
