package com.relay.attribution;

/** Handles one outbox_event.event_type value. Runs inside the worker transaction. */
public interface OutboxEventHandler {

    String eventType();

    void handle(long aggregateId);
}
