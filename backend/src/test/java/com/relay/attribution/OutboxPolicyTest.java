package com.relay.attribution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OutboxPolicyTest {

    @ParameterizedTest
    @CsvSource({
            "1, 2",
            "2, 8",
            "3, 30",
            "4, 120"
    })
    void failedAttemptsWaitLongerEachTime(int attempt, long expectedSeconds) {
        assertThat(OutboxPolicy.delayAfter(attempt))
                .isEqualTo(Duration.ofSeconds(expectedSeconds));
    }

    @ParameterizedTest
    @CsvSource({"5", "6"})
    void thereIsNoDelayAfterTheFinalAttempt(int attempt) {
        assertThat(OutboxPolicy.MAX_ATTEMPTS).isEqualTo(5);
        assertThatThrownBy(() -> OutboxPolicy.delayAfter(attempt))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
