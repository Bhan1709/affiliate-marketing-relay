package com.relay.attribution;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.relay.MySqlTest;

@SpringBootTest
class OutboxRepositoryTest extends MySqlTest {

    private static final String TEST_EVENT = "TEST_LOCK";

    @Autowired
    private OutboxRepository outbox;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM outbox_event WHERE event_type = :eventType")
                .param("eventType", TEST_EVENT)
                .update();
    }

    @Test
    void returnsOnlyNewNotesThatAreDue() {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 12, 0);
        long due = insert("NEW", 1, now.minusSeconds(1));
        insert("NEW", 2, now.plusSeconds(1));
        insert("DONE", 3, now.minusSeconds(1));
        insert("FAILED", 4, now.minusSeconds(1));

        List<OutboxEvent> locked = new TransactionTemplate(transactions)
                .execute(status -> outbox.lockDue(now, 20));

        assertThat(locked).extracting(OutboxEvent::id).containsExactly(due);
    }

    @Test
    void aSecondWorkerSkipsRowsLockedByTheFirstWorker() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 12, 0);
        long first = insert("NEW", 1, now.minusSeconds(1));
        long second = insert("NEW", 2, now.minusSeconds(1));

        TransactionTemplate tx = new TransactionTemplate(transactions);
        CountDownLatch firstHasLock = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<List<OutboxEvent>> firstWorker = new AtomicReference<>();
        AtomicReference<Throwable> workerError = new AtomicReference<>();

        Thread worker = new Thread(() -> {
            try {
                tx.executeWithoutResult(status -> {
                    firstWorker.set(outbox.lockDue(now, 1));
                    firstHasLock.countDown();
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
            } catch (Throwable failure) {
                workerError.set(failure);
            }
        });
        worker.start();
        try {
            assertThat(firstHasLock.await(5, TimeUnit.SECONDS)).isTrue();
            List<OutboxEvent> secondWorker = tx.execute(
                    status -> outbox.lockDue(now, 20));

            assertThat(firstWorker.get()).extracting(OutboxEvent::id)
                    .containsExactly(first);
            assertThat(secondWorker).extracting(OutboxEvent::id)
                    .containsExactly(second);
        } finally {
            release.countDown();
            worker.join(5_000);
        }
        assertThat(workerError.get()).isNull();
    }

    private long insert(String status, long aggregateId, LocalDateTime nextAttemptAt) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO outbox_event (event_type, aggregate_id, status, next_attempt_at)
                VALUES (:eventType, :aggregateId, :status, :nextAttemptAt)
                """)
                .param("eventType", TEST_EVENT)
                .param("aggregateId", aggregateId)
                .param("status", status)
                .param("nextAttemptAt", nextAttemptAt)
                .update(key);
        return key.getKey().longValue();
    }
}
