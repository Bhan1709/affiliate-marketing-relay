package com.relay.attribution;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

/** The structured explanation saved in attribution.reason_json. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AttributionReason(
        CreditPolicy policy,
        int windowDays,
        int candidateCount,
        Winner winner,
        List<RejectedClick> rejected,
        String rejectionReason) {

    public record Winner(String clickId, long partnerId) {
    }

    public record RejectedClick(String clickId, long partnerId, String reason) {
    }
}
