package com.relay.catalog;

import java.util.Optional;

/** How other modules read tracking links without touching catalog's tables. */
public interface TrackingLinkLookup {
     /** The active link for this token, or empty if there is none. */
    Optional<TrackingLink> findActiveByToken(String token);
}
