package com.relay.attribution;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Drains due outbox notes in small locked batches. */
@Component
public class AttributionWorker {

    public static final int BATCH_SIZE = 20;
    private static final int MAX_ERROR_LENGTH = 1000;
    private static final Logger log = LoggerFactory.getLogger(AttributionWorker.class);

    private final OutboxRepository outbox;
    private final Map<String, OutboxEventHandler> handlers;
    private final TransactionTemplate outer;
    private final TransactionTemplate nested;
    private final Clock clock;

    public AttributionWorker(OutboxRepository outbox, List<OutboxEventHandler> handlers,
                             PlatformTransactionManager transactions, Clock clock) {
        this.outbox = outbox;
        this.handlers = handlers.stream()
                .collect(Collectors.toUnmodifiableMap(OutboxEventHandler::eventType, Function.identity()));
        this.outer = new TransactionTemplate(transactions);
        this.nested = new TransactionTemplate(transactions);
        this.nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        this.clock = clock;
    }

    /** Checks the outbox every half second (configurable for tests/tuning). */
    @Scheduled(fixedDelayString = "${relay.attribution.worker.interval-ms:500}")
    public void scheduledRun() {
        drain();
    }

    /** Process due notes until fewer than one full batch remains. */
    public int drain() {
        int total = 0;
        int processed;
        do {
            processed = processBatch();
            total += processed;
        } while (processed >= BATCH_SIZE);
        return total;
    }

    /**
     * Locks up to {@link #BATCH_SIZE} due rows in one transaction. Each note runs
     * in a savepoint, so a failed handler rolls back its partial writes before
     * its retry is scheduled.
     */
    public int processBatch() {
        Integer processed = outer.execute(status -> {
            Instant now = clock.instant();
            LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
            List<OutboxEvent> due = outbox.lockDue(nowUtc, BATCH_SIZE);
            for (OutboxEvent event : due) {
                try {
                    OutboxEventHandler handler = handlers.get(event.eventType());
                    if (handler == null) {
                        throw new IllegalStateException(
                                "No handler for outbox event type '" + event.eventType() + "'");
                    }
                    nested.executeWithoutResult(inner -> handler.handle(event.aggregateId()));
                    outbox.markDone(event.id(), nowUtc);
                } catch (RuntimeException failure) {
                    recordFailure(event, now, nowUtc, failure);
                }
            }
            return due.size();
        });
        return processed == null ? 0 : processed;
    }

    private void recordFailure(OutboxEvent event, Instant now, LocalDateTime nowUtc,
                               RuntimeException failure) {
        int attempts = event.attempts() + 1;
        String message = errorMessage(failure);
        if (attempts >= OutboxPolicy.MAX_ATTEMPTS) {
            log.error("Outbox note {} failed after {} attempts and is now FAILED: {}",
                    event.id(), attempts, message);
            outbox.markFailed(event.id(), attempts, nowUtc, message);
            return;
        }
        Duration delay = OutboxPolicy.delayAfter(attempts);
        LocalDateTime nextAttemptAt = LocalDateTime.ofInstant(
                now.plus(delay), ZoneOffset.UTC);
        log.warn("Outbox note {} failed on attempt {}; retrying in {}: {}",
                event.id(), attempts, delay, message);
        outbox.markRetry(event.id(), attempts, nextAttemptAt, message);
    }

    private static String errorMessage(RuntimeException failure) {
        String detail = failure.getMessage();
        String full = detail == null || detail.isBlank()
                ? failure.getClass().getSimpleName()
                : failure.getClass().getSimpleName() + ": " + detail;
        return full.length() <= MAX_ERROR_LENGTH ? full : full.substring(0, MAX_ERROR_LENGTH);
    }
}
