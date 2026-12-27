package com.relay.attribution;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

/** Everything the rules need to make one decision, with no database access. */
public record AttributionInput(
        long programId,
        String conversionClickId,
        String conversionVisitorKey,
        Instant saleAt,
        BigDecimal saleAmount,
        CreditPolicy policy,
        int windowDays,
        PayoutType payoutType,
        BigDecimal payoutValue,
        List<ClickCandidate> clicks,
        List<CartTouch> cartTouches) {
}
