package com.relay.attribution;

/** A due row from outbox_event, already locked for this worker transaction. */
public record OutboxEvent(long id, String eventType, long aggregateId, int attempts) {
}
