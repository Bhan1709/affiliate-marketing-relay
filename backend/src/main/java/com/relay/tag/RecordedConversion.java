package com.relay.tag;

/** The stored conversion, and whether this request is the one that created it. */
public record RecordedConversion(long id, String orderRef, String status, boolean created) {
}
