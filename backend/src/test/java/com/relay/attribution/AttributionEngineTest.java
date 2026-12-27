package com.relay.attribution;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

class AttributionEngineTest {

    private static final Instant SALE = Instant.parse("2026-01-01T12:00:00Z");
    private static final String VISITOR = "visitor-1";

    private final AttributionEngine engine = new AttributionEngine();

    @Test
    void lastClickGivesTheSaleToTheMostRecentClick() {
        ClickCandidate older = click("c1", 9, SALE.minus(Duration.ofDays(10)));
        ClickCandidate newer = click("c2", 7, SALE.minus(Duration.ofDays(1)));

        AttributionDecision decision = engine.decide(input(
                CreditPolicy.LAST_CLICK, List.of(older, newer), List.of()));

        assertThat(decision.attributed()).isTrue();
        assertThat(decision.winner().clickId()).isEqualTo("c2");
        assertThat(decision.winner().partnerId()).isEqualTo(7);
        assertThat(decision.commissionAmount()).isEqualByComparingTo("14.40");
        assertThat(decision.reason().policy()).isEqualTo(CreditPolicy.LAST_CLICK);
        assertThat(decision.reason().windowDays()).isEqualTo(30);
        assertThat(decision.reason().candidateCount()).isEqualTo(2);
        assertThat(decision.reason().winner()).isEqualTo(
                new AttributionReason.Winner("c2", 7));
        assertThat(decision.reason().rejected()).containsExactly(
                new AttributionReason.RejectedClick(
                        "c1", 9, "SUPERSEDED_BY_LATER_CLICK"));
        assertThat(decision.reason().rejectionReason()).isNull();
    }

    @Test
    void firstClickGivesTheSaleToTheEarliestClick() {
        ClickCandidate older = click("c1", 9, SALE.minus(Duration.ofDays(10)));
        ClickCandidate newer = click("c2", 7, SALE.minus(Duration.ofDays(1)));

        AttributionDecision decision = engine.decide(input(
                CreditPolicy.FIRST_CLICK, List.of(newer, older), List.of()));

        assertThat(decision.attributed()).isTrue();
        assertThat(decision.winner().clickId()).isEqualTo("c1");
        assertThat(decision.reason().rejected()).containsExactly(
                new AttributionReason.RejectedClick(
                        "c2", 7, "SUPERSEDED_BY_EARLIER_CLICK"));
    }

    @Test
    void lastToCartUsesTheClickTiedToTheLatestCartEvenIfAnotherClickWasLater() {
        ClickCandidate cartWinner = click("c1", 9, SALE.minus(Duration.ofDays(10)));
        ClickCandidate laterClick = click("c2", 7, SALE.minus(Duration.ofDays(5)));
        List<CartTouch> carts = List.of(
                new CartTouch("c2", SALE.minus(Duration.ofDays(4))),
                new CartTouch("c1", SALE.minus(Duration.ofDays(2))));

        AttributionDecision decision = engine.decide(input(
                CreditPolicy.LAST_TO_CART, List.of(cartWinner, laterClick), carts));

        assertThat(decision.winner().clickId()).isEqualTo("c1");
        assertThat(decision.reason().rejected()).containsExactly(
                new AttributionReason.RejectedClick(
                        "c2", 7, "SUPERSEDED_BY_LATER_CART"));
    }

    @Test
    void lastToCartRejectsAClickThatNeverReachedTheCart() {
        ClickCandidate noCart = click("c1", 9, SALE.minus(Duration.ofDays(2)));

        AttributionDecision decision = engine.decide(input(
                CreditPolicy.LAST_TO_CART, List.of(noCart), List.of()));

        assertThat(decision.attributed()).isFalse();
        assertThat(decision.rejectionReason()).isEqualTo("NO_ELIGIBLE_CLICK");
        assertThat(decision.winner()).isNull();
        assertThat(decision.commissionAmount()).isEqualByComparingTo("0.00");
        assertThat(decision.reason().rejected()).containsExactly(
                new AttributionReason.RejectedClick("c1", 9, "NO_CART_EVENT"));
    }

    @Test
    void noClicksMeansNoEligibleClickAndNoCommission() {
        AttributionDecision decision = engine.decide(input(
                CreditPolicy.LAST_CLICK, List.of(), List.of()));

        assertThat(decision.attributed()).isFalse();
        assertThat(decision.rejectionReason()).isEqualTo("NO_ELIGIBLE_CLICK");
        assertThat(decision.winner()).isNull();
        assertThat(decision.commissionAmount()).isEqualByComparingTo("0");
        assertThat(decision.reason().winner()).isNull();
        assertThat(decision.reason().candidateCount()).isZero();
    }

    static Stream<Arguments> rejectedClicks() {
        return Stream.of(
                Arguments.of(clickOn("c1", 2, 1L, VISITOR, false, 9,
                        SALE.minus(Duration.ofDays(1))), "WRONG_PROGRAM"),
                Arguments.of(clickOn("c1", 1, 1L, "other-visitor", false, 9,
                        SALE.minus(Duration.ofDays(1))), "DIFFERENT_VISITOR"),
                Arguments.of(clickOn("c1", 1, 1L, VISITOR, true, 9,
                        SALE.minus(Duration.ofDays(1))), "BOT_CLICK"),
                Arguments.of(new ClickCandidate("c1", 1L, 9L, false, 1L, 0, VISITOR,
                        SALE.minus(Duration.ofDays(1)), false), "PARTNER_NOT_ACTIVE"),
                Arguments.of(clickOn("c1", 1, 1L, VISITOR, false, 9,
                        SALE.plusMillis(1)), "CLICK_AFTER_CONVERSION"),
                Arguments.of(clickOn("c1", 1, 1L, VISITOR, false, 9,
                        SALE.minus(Duration.ofDays(30)).minusMillis(1)),
                        "OUTSIDE_REFERRAL_WINDOW"));
    }

    @ParameterizedTest(name = "rejects a click with reason {1}")
    @MethodSource("rejectedClicks")
    void rejectsIneligibleClicksWithAReason(ClickCandidate candidate, String expectedReason) {
        AttributionInput input = new AttributionInput(
                1L, "conversion-click", VISITOR, SALE, new BigDecimal("180.00"),
                CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT, new BigDecimal("8.0000"),
                List.of(candidate), List.of());

        AttributionDecision decision = engine.decide(input);

        assertThat(decision.attributed()).isFalse();
        assertThat(decision.rejectionReason()).isEqualTo("NO_ELIGIBLE_CLICK");
        assertThat(decision.reason().rejected()).containsExactly(
                new AttributionReason.RejectedClick(
                        candidate.clickId(), candidate.partnerId(), expectedReason));
    }

    @Test
    void rejectsInactivePartners() {
        ClickCandidate paused = new ClickCandidate(
                "c1", 1L, 9L, false, 1L, 0, VISITOR,
                SALE.minus(Duration.ofDays(1)), false);

        AttributionDecision decision = engine.decide(input(
                CreditPolicy.LAST_CLICK, List.of(paused), List.of()));

        assertThat(decision.reason().rejected().getFirst().reason())
                .isEqualTo("PARTNER_NOT_ACTIVE");
    }

    @Test
    void includesClicksExactlyAtTheWindowEdgeAndAtTheSaleMoment() {
        ClickCandidate edge = click("c1", 9, SALE.minus(Duration.ofDays(30)));
        ClickCandidate atSale = click("c2", 7, SALE);

        AttributionDecision decision = engine.decide(input(
                CreditPolicy.LAST_CLICK, List.of(edge, atSale), List.of()));

        assertThat(decision.winner().clickId()).isEqualTo("c2");
        assertThat(decision.reason().rejected()).extracting(
                AttributionReason.RejectedClick::reason)
                .containsOnly("SUPERSEDED_BY_LATER_CLICK");
    }

    @Test
    void visitorKeyMatchesWhenTheClickIdWasLost() {
        ClickCandidate sameVisitor = new ClickCandidate(
                "c1", 1L, 9L, true, 1L, 0, VISITOR,
                SALE.minus(Duration.ofDays(1)), false);
        AttributionInput input = new AttributionInput(
                1L, null, VISITOR, SALE, new BigDecimal("100.00"),
                CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT, new BigDecimal("8.0000"),
                List.of(sameVisitor), List.of());

        AttributionDecision decision = engine.decide(input);

        assertThat(decision.attributed()).isTrue();
        assertThat(decision.winner().clickId()).isEqualTo("c1");
    }

    @Test
    void clickIdMatchesWhenTheConversionHasNoVisitorKey() {
        ClickCandidate sameClick = new ClickCandidate(
                "c1", 1L, 9L, true, 1L, 0, null,
                SALE.minus(Duration.ofDays(1)), false);
        AttributionInput input = new AttributionInput(
                1L, "c1", null, SALE, new BigDecimal("100.00"),
                CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT, new BigDecimal("8.0000"),
                List.of(sameClick), List.of());

        AttributionDecision decision = engine.decide(input);

        assertThat(decision.attributed()).isTrue();
        assertThat(decision.winner().clickId()).isEqualTo("c1");
    }

    static Stream<Arguments> tieBreakers() {
        Instant sameTime = SALE.minus(Duration.ofDays(1));
        return Stream.of(
                Arguments.of(
                        new ClickCandidate("low-priority", 1L, 7L, true, 1L, 1, VISITOR, sameTime, false),
                        new ClickCandidate("high-priority", 1L, 9L, true, 2L, 5, VISITOR, sameTime, false),
                        "high-priority"),
                Arguments.of(
                        new ClickCandidate("partner-9", 1L, 9L, true, 1L, 0, VISITOR, sameTime, false),
                        new ClickCandidate("partner-7", 1L, 7L, true, 1L, 0, VISITOR, sameTime, false),
                        "partner-7"));
    }

    @ParameterizedTest(name = "tie picks {2}")
    @MethodSource("tieBreakers")
    void tiesAreBrokenByPriorityThenLowerPartnerId(ClickCandidate a, ClickCandidate b,
                                                   String expectedWinner) {
        AttributionDecision decision = engine.decide(input(
                CreditPolicy.LAST_CLICK, List.of(a, b), List.of()));

        assertThat(decision.winner().clickId()).isEqualTo(expectedWinner);
    }

    @ParameterizedTest(name = "{0} {1} x {2} rounds to {3}")
    @CsvSource({
            "PERCENT, 180.00, 8.0000, 14.40",
            "PERCENT, 0.05, 10.0000, 0.01",
            "PERCENT, 0.04, 10.0000, 0.00",
            "PERCENT, 10.00, 7.5000, 0.75",
            "PERCENT, 100.00, 33.3333, 33.33",
            "FLAT, 180.00, 5.0050, 5.01",
            "FLAT, 0.00, 14.40, 14.40"
    })
    void commissionRoundsOnceHalfUp(PayoutType type, BigDecimal saleAmount,
                                    BigDecimal payoutValue, BigDecimal expected) {
        BigDecimal actual = AttributionEngine.commission(saleAmount, type, payoutValue);

        assertThat(actual).isEqualByComparingTo(expected);
        assertThat(actual.scale()).isEqualTo(2);
    }

    private static AttributionInput input(CreditPolicy policy, List<ClickCandidate> clicks,
                                          List<CartTouch> carts) {
        return new AttributionInput(
                1L, "conversion-click", VISITOR, SALE, new BigDecimal("180.00"),
                policy, 30, PayoutType.PERCENT, new BigDecimal("8.0000"),
                clicks, carts);
    }

    private static ClickCandidate click(String id, long partnerId, Instant at) {
        return clickOn(id, 1L, 1L, VISITOR, false, partnerId, at);
    }

    private static ClickCandidate clickOn(String id, long programId, long linkId,
                                          String visitor, boolean bot, long partnerId,
                                          Instant at) {
        return new ClickCandidate(
                id, programId, partnerId, true, linkId, 0, visitor, at, bot);
    }
}
