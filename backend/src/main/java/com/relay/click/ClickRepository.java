package com.relay.click;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ClickRepository {

    private static final int MAX_REFERER = 1024;
    private static final int MAX_USER_AGENT = 512;

    private static final String INSERT = """
            INSERT INTO click
              (click_id, program_id, partner_id, tracking_link_id, visitor_key,
               destination_url, referer, user_agent, dedupe_bucket, occurred_at)
            VALUES
              (:clickId, :programId, :partnerId, :trackingLinkId, :visitorKey,
               :destinationUrl, :referer, :userAgent, :dedupeBucket, :occurredAt)
            """;

    private static final String FIND_BY_DEDUPE_KEY = """
            SELECT click_id
            FROM click
            WHERE program_id = :programId
              AND partner_id = :partnerId
              AND visitor_key = :visitorKey
              AND dedupe_bucket = :dedupeBucket
            """;

    private final JdbcClient jdbc;

    public ClickRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Records a click and returns the ID that identifies this visit.
     *
     * If the same visitor already clicked the same partner inside this window,
     * nothing is written and the existing click's ID is returned instead.
     */
    public String insertOrReuse(NewClick click) {
        try {
            insert(click);
            return click.clickId();
        } catch (DuplicateKeyException duplicate) {
            return findExistingClickId(click)
                    .orElseThrow(() -> new IllegalStateException(
                            "duplicate key but no click for bucket " + click.dedupeBucket(),
                            duplicate));
        }
    }

    private void insert(NewClick click) {
        jdbc.sql(INSERT)
                .param("clickId", click.clickId())
                .param("programId", click.programId())
                .param("partnerId", click.partnerId())
                .param("trackingLinkId", click.trackingLinkId())
                .param("visitorKey", click.visitorKey())
                .param("destinationUrl", click.destinationUrl())
                .param("referer", click.referer())
                .param("userAgent", click.userAgent())
                .param("dedupeBucket", click.dedupeBucket())
                .param("occurredAt", LocalDateTime.ofInstant(click.occurredAt(), ZoneOffset.UTC))
                .param("referer", truncate(click.referer(), MAX_REFERER))
                .param("userAgent", truncate(click.userAgent(), MAX_USER_AGENT))
                .update();
    }

    private Optional<String> findExistingClickId(NewClick click) {
        return jdbc.sql(FIND_BY_DEDUPE_KEY)
                .param("programId", click.programId())
                .param("partnerId", click.partnerId())
                .param("visitorKey", click.visitorKey())
                .param("dedupeBucket", click.dedupeBucket())
                .query(String.class)
                .optional();
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
