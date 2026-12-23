package com.relay.catalog;

public record TrackingLink(
    long id,
    long programId,
    long partnerId,
    long eventTypeId,
    String destinationUrl,
    String campaign
) {
    
}
