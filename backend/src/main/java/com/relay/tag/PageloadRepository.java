package com.relay.tag;

import java.time.LocalDateTime;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PageloadRepository {

    private static final String INSERT = """
            INSERT INTO pageload
              (program_id, click_id, visitor_key, url, referer, occurred_at)
            VALUES
              (:programId, :clickId, :visitorKey, :url, :referer, :occurredAt)
            """;

    private static final String MARK_ATTRIBUTABLE = """
            UPDATE click
            SET attributable = 1
            WHERE click_id = :clickId
              AND program_id = :programId
              AND attributable = 0
            """;

    private final JdbcClient jdbc;

    public PageloadRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(long programId, String clickId, String visitorKey,
                       String url, String referer, LocalDateTime occurredAtUtc) {
        jdbc.sql(INSERT)
                .param("programId", programId)
                .param("clickId", clickId)
                .param("visitorKey", visitorKey)
                .param("url", url)
                .param("referer", referer)
                .param("occurredAt", occurredAtUtc)
                .update();
    }

    /** Marks the click as confirmed by the tag. Returns 0 for an unknown click. */
    public int markClickAttributable(String clickId, long programId) {
        return jdbc.sql(MARK_ATTRIBUTABLE)
                .param("clickId", clickId)
                .param("programId", programId)
                .update();
    }
}
