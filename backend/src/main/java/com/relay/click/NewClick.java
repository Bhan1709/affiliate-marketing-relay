package com.relay.click;

import java.time.Instant;

/** One click, ready to be written. The ID is already minted and signed. */
public record NewClick(
    String clickId,
        long programId,
        long partnerId,
        long trackingLinkId,
        String visitorKey,
        String destinationUrl,
        String referer,
        String userAgent,
        long dedupeBucket,
        Instant occurredAt
) {
    
}
