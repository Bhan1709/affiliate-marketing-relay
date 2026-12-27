package com.relay.attribution;

import java.math.BigDecimal;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

/** The result of running the attribution rules for one conversion. */
public record AttributionDecision(
        boolean attributed,
        String rejectionReason,
        CreditPolicy policy,
        int windowDays,
        ClickCandidate winner,
        PayoutType payoutType,
        BigDecimal payoutValue,
        BigDecimal commissionAmount,
        AttributionReason reason) {
}
