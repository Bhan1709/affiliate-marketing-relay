package com.relay.attribution;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OutboxRepository {

    private static final String LOCK_DUE = """
            SELECT id, event_type, aggregate_id, attempts
            FROM outbox_event
            WHERE status = 'NEW'
              AND next_attempt_at <= :now
            ORDER BY id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """;

    private static final String MARK_DONE = """
            UPDATE outbox_event
            SET status = 'DONE',
                processed_at = :now,
                last_error = NULL
            WHERE id = :id AND status = 'NEW'
            """;

    private static final String MARK_RETRY = """
            UPDATE outbox_event
            SET attempts = :attempts,
                next_attempt_at = :nextAttemptAt,
                last_error = :lastError
            WHERE id = :id AND status = 'NEW'
            """;

    private static final String MARK_FAILED = """
            UPDATE outbox_event
            SET status = 'FAILED',
                attempts = :attempts,
                processed_at = :now,
                last_error = :lastError
            WHERE id = :id AND status = 'NEW'
            """;

    private final JdbcClient jdbc;

    public OutboxRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Locks due notes; other workers skip locked rows and take the next ones. */
    public List<OutboxEvent> lockDue(LocalDateTime nowUtc, int limit) {
        return jdbc.sql(LOCK_DUE)
                .param("now", nowUtc)
                .param("limit", limit)
                .query((rs, rowNum) -> new OutboxEvent(
                        rs.getLong("id"),
                        rs.getString("event_type"),
                        rs.getLong("aggregate_id"),
                        rs.getInt("attempts")))
                .list();
    }

    public int markDone(long id, LocalDateTime nowUtc) {
        return jdbc.sql(MARK_DONE)
                .param("now", nowUtc)
                .param("id", id)
                .update();
    }

    public int markRetry(long id, int attempts, LocalDateTime nextAttemptAtUtc,
                         String lastError) {
        return jdbc.sql(MARK_RETRY)
                .param("attempts", attempts)
                .param("nextAttemptAt", nextAttemptAtUtc)
                .param("lastError", lastError)
                .param("id", id)
                .update();
    }

    public int markFailed(long id, int attempts, LocalDateTime nowUtc, String lastError) {
        return jdbc.sql(MARK_FAILED)
                .param("attempts", attempts)
                .param("now", nowUtc)
                .param("lastError", lastError)
                .param("id", id)
                .update();
    }
}
