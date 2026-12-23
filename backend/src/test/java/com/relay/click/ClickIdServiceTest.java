package com.relay.click;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class ClickIdServiceTest {
    private final ClickProperties properties =
            new ClickProperties("test-secret-that-is-at-least-32-bytes-long", Duration.ofMinutes(30));

    private final ClickIdService service = new ClickIdService(properties);

    @Test
    void mintedIdIsUlidDotSixCharacters() {
        assertThat(service.mint()).matches("[0-9A-HJKMNP-TV-Z]{26}\\.[A-Za-z0-9_-]{6}");
    }

    @Test
    void aMintedIdVerifies() {
        assertThat(service.verify(service.mint())).isTrue();
    }

    @Test
    void twoMintedIdsAreDifferent() {
        assertThat(service.mint()).isNotEqualTo(service.mint());
    }

    @Test
    void changingTheSignatureBreaksIt() {
        String id = service.mint();
        char last = id.charAt(id.length() - 1);
        String tampered = id.substring(0, id.length() - 1) + (last == 'A' ? 'B' : 'A');

        assertThat(service.verify(tampered)).isFalse();
    }

    @Test
    void changingTheUlidBreaksIt() {
        String id = service.mint();
        char first = id.charAt(0);
        String tampered = (first == 'A' ? 'B' : 'A') + id.substring(1);

        assertThat(service.verify(tampered)).isFalse();
    }

    @Test
    void rejectsAnythingThatIsNotAWellFormedClickId() {
        assertThat(service.verify(null)).isFalse();
        assertThat(service.verify("")).isFalse();
        assertThat(service.verify("hello")).isFalse();
        assertThat(service.verify("01J8ZK4M2Q7X9P3N6T1W8Y5B0R")).isFalse();         // no signature
        assertThat(service.verify("01J8ZK4M2Q7X9P3N6T1W8Y5B0R.abc")).isFalse();     // too short
        assertThat(service.verify("01J8ZK4M2Q7X9P3N6T1W8Y5B0R.abcdefg")).isFalse(); // too long
    }

    @Test
    void anIdSignedWithAnotherSecretDoesNotVerify() {
        ClickIdService other = new ClickIdService(
                new ClickProperties("a-completely-different-secret-32-bytes", Duration.ofMinutes(30)));

        assertThat(service.verify(other.mint())).isFalse();
    }

}
