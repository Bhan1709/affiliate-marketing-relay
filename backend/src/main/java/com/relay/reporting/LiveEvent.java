package com.relay.reporting;

import java.time.Instant;
import java.util.Map;

/** One thing that just happened, pushed to the console's live inspector. */
public record LiveEvent(String type, Instant at, long programId, Map<String, Object> data) {
}
