package com.relay.attribution;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

/**
 * The attribution rules, in plain Java.
 *
 * This class deliberately has no Spring annotations and does not touch the
 * database: given the same inputs it always returns the same decision, which
 * makes every rule cheap to test and easy to explain.
 */
public class AttributionEngine {

    public static final String NO_ELIGIBLE_CLICK = "NO_ELIGIBLE_CLICK";
    private static final int MONEY_SCALE = 2;

    public AttributionDecision decide(AttributionInput input) {
        Map<String, Instant> latestCartByClick = latestCartByClick(input);

        List<ClickCandidate> eligible = new ArrayList<>();
        List<AttributionReason.RejectedClick> rejected = new ArrayList<>();

        for (ClickCandidate click : input.clicks()) {
            String reason = rejectionReason(click, input, latestCartByClick);
            if (reason == null) {
                eligible.add(click);
            } else {
                rejected.add(reject(click, reason));
            }
        }

        ClickCandidate winner = chooseWinner(eligible, input.policy(), latestCartByClick);
        if (winner == null) {
            AttributionReason reason = new AttributionReason(
                    input.policy(), input.windowDays(), input.clicks().size(),
                    null, List.copyOf(rejected), NO_ELIGIBLE_CLICK);
            return new AttributionDecision(
                    false, NO_ELIGIBLE_CLICK, input.policy(), input.windowDays(),
                    null, input.payoutType(), input.payoutValue(),
                    zeroMoney(), reason);
        }

        for (ClickCandidate click : eligible) {
            if (click != winner) {
                rejected.add(reject(click, supersededReason(input.policy())));
            }
        }

        BigDecimal commission = commission(
                input.saleAmount(), input.payoutType(), input.payoutValue());
        AttributionReason reason = new AttributionReason(
                input.policy(), input.windowDays(), input.clicks().size(),
                new AttributionReason.Winner(winner.clickId(), winner.partnerId()),
                List.copyOf(rejected), null);
        return new AttributionDecision(
                true, null, input.policy(), input.windowDays(), winner,
                input.payoutType(), input.payoutValue(), commission, reason);
    }

    /** sale amount x rate (percent) or the fixed payout, rounded once to cents. */
    public static BigDecimal commission(BigDecimal saleAmount, PayoutType type, BigDecimal value) {
        BigDecimal raw = switch (type) {
            case FLAT -> value;
            case PERCENT -> saleAmount.multiply(value).movePointLeft(2);
        };
        return raw.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private static Map<String, Instant> latestCartByClick(AttributionInput input) {
        Map<String, Instant> latest = new HashMap<>();
        if (input.cartTouches() == null) {
            return latest;
        }
        for (CartTouch touch : input.cartTouches()) {
            if (touch.clickId() == null || touch.occurredAt() == null
                    || touch.occurredAt().isAfter(input.saleAt())) {
                continue;
            }
            latest.merge(touch.clickId(), touch.occurredAt(),
                    (existing, candidate) -> candidate.isAfter(existing) ? candidate : existing);
        }
        return latest;
    }

    private static String rejectionReason(ClickCandidate click, AttributionInput input,
                                          Map<String, Instant> latestCartByClick) {
        if (click.programId() != input.programId()) {
            return "WRONG_PROGRAM";
        }
        boolean sameVisitor = (input.conversionVisitorKey() != null
                && input.conversionVisitorKey().equals(click.visitorKey()))
                || (input.conversionClickId() != null
                && input.conversionClickId().equals(click.clickId()));
        if (!sameVisitor) {
            return "DIFFERENT_VISITOR";
        }
        if (click.bot()) {
            return "BOT_CLICK";
        }
        if (!click.partnerActive()) {
            return "PARTNER_NOT_ACTIVE";
        }
        if (click.clickedAt().isAfter(input.saleAt())) {
            return "CLICK_AFTER_CONVERSION";
        }
        Instant earliest = input.saleAt().minus(Duration.ofDays(input.windowDays()));
        if (click.clickedAt().isBefore(earliest)) {
            return "OUTSIDE_REFERRAL_WINDOW";
        }
        if (input.policy() == CreditPolicy.LAST_TO_CART) {
            Instant cartAt = latestCartByClick.get(click.clickId());
            if (cartAt == null || cartAt.isBefore(click.clickedAt())) {
                return "NO_CART_EVENT";
            }
        }
        return null;
    }

    private static ClickCandidate chooseWinner(List<ClickCandidate> eligible, CreditPolicy policy,
                                               Map<String, Instant> latestCartByClick) {
        ClickCandidate winner = null;
        for (ClickCandidate candidate : eligible) {
            if (winner == null || beats(candidate, winner, policy, latestCartByClick)) {
                winner = candidate;
            }
        }
        return winner;
    }

    /** True when {@code a} is the better candidate; ties always resolve the same way. */
    private static boolean beats(ClickCandidate a, ClickCandidate b, CreditPolicy policy,
                                 Map<String, Instant> latestCartByClick) {
        int primary = switch (policy) {
            case LAST_CLICK -> a.clickedAt().compareTo(b.clickedAt());
            case FIRST_CLICK -> b.clickedAt().compareTo(a.clickedAt());
            case LAST_TO_CART -> latestCartByClick.get(a.clickId())
                    .compareTo(latestCartByClick.get(b.clickId()));
        };
        if (primary != 0) {
            return primary > 0;
        }
        // Same moment (or same cart time): later click, higher link priority,
        // then lower partner id, then click id for a total deterministic order.
        if (!a.clickedAt().equals(b.clickedAt())) {
            return a.clickedAt().isAfter(b.clickedAt());
        }
        if (a.linkPriority() != b.linkPriority()) {
            return a.linkPriority() > b.linkPriority();
        }
        if (a.partnerId() != b.partnerId()) {
            return a.partnerId() < b.partnerId();
        }
        return a.clickId().compareTo(b.clickId()) < 0;
    }

    private static String supersededReason(CreditPolicy policy) {
        return switch (policy) {
            case LAST_CLICK -> "SUPERSEDED_BY_LATER_CLICK";
            case FIRST_CLICK -> "SUPERSEDED_BY_EARLIER_CLICK";
            case LAST_TO_CART -> "SUPERSEDED_BY_LATER_CART";
        };
    }

    private static AttributionReason.RejectedClick reject(ClickCandidate click, String reason) {
        return new AttributionReason.RejectedClick(click.clickId(), click.partnerId(), reason);
    }

    private static BigDecimal zeroMoney() {
        return BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
