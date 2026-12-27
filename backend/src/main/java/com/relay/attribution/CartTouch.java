package com.relay.attribution;

import java.time.Instant;

/** An "add to cart" conversion, tied to the click that started the visit. */
public record CartTouch(String clickId, Instant occurredAt) {
}
