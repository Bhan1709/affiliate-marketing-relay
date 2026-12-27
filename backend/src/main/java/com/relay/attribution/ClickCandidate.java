package com.relay.attribution;

import java.time.Instant;

/** One click that might win a conversion. */
public record ClickCandidate(
        String clickId,
        long programId,
        long partnerId,
        boolean partnerActive,
        long trackingLinkId,
        int linkPriority,
        String visitorKey,
        Instant clickedAt,
        boolean bot) {
}
