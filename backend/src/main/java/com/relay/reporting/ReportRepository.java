package com.relay.reporting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class ReportRepository {

    private static final String CLICKS_BY_DAY = """
            SELECT DATE(occurred_at) AS day,
                   COUNT(*) AS initiated,
                   COALESCE(SUM(attributable), 0) AS attributable
            FROM click
            WHERE program_id = :programId
              AND occurred_at >= :fromUtc
              AND occurred_at < :toUtc
              AND is_bot = 0
            GROUP BY DATE(occurred_at)
            ORDER BY day
            """;

    private static final String SALES_BY_DAY = """
            SELECT DATE(occurred_at) AS day,
                   COUNT(*) AS conversions,
                   COALESCE(SUM(CASE WHEN status IN ('ATTRIBUTED', 'REVERSED') THEN 1 ELSE 0 END), 0)
                     AS attributed_conversions,
                   COALESCE(SUM(CASE WHEN status IN ('ATTRIBUTED', 'REVERSED') THEN amount ELSE 0 END), 0)
                     AS attributed_sales_amount
            FROM conversion
            WHERE program_id = :programId
              AND occurred_at >= :fromUtc
              AND occurred_at < :toUtc
            GROUP BY DATE(occurred_at)
            ORDER BY day
            """;

    private static final String PARTNER_LEADERBOARD = """
            SELECT p.id, p.name, p.slug, p.status,
                   (SELECT COUNT(*) FROM click c
                     WHERE c.program_id = p.program_id AND c.partner_id = p.id AND c.is_bot = 0)
                     AS clicks,
                   (SELECT COUNT(*) FROM attribution a
                     WHERE a.program_id = p.program_id AND a.partner_id = p.id)
                     AS attributed_conversions,
                   (SELECT COALESCE(SUM(conv.amount), 0)
                      FROM attribution a JOIN conversion conv ON conv.id = a.conversion_id
                     WHERE a.program_id = p.program_id AND a.partner_id = p.id)
                     AS attributed_sales_amount,
                   (SELECT COALESCE(SUM(l.amount), 0) FROM action_ledger l
                     WHERE l.program_id = p.program_id AND l.partner_id = p.id AND l.kind = 'CREDIT')
                     AS credited,
                   (SELECT COALESCE(SUM(l.amount), 0) FROM action_ledger l
                     WHERE l.program_id = p.program_id AND l.partner_id = p.id AND l.kind = 'REVERSAL')
                     AS reversed,
                   (SELECT COALESCE(SUM(l.amount), 0) FROM action_ledger l
                     WHERE l.program_id = p.program_id AND l.partner_id = p.id)
                     AS net_owed
            FROM partner p
            WHERE p.program_id = :programId
            ORDER BY net_owed DESC, p.id
            """;

    private static final String FAILED_OUTBOX_BASE = """
            SELECT o.id, o.event_type, o.aggregate_id, o.status, o.attempts,
                   o.next_attempt_at, o.created_at, o.processed_at, o.last_error,
                   c.program_id, c.order_ref
            FROM outbox_event o
            LEFT JOIN conversion c ON c.id = o.aggregate_id
            WHERE o.status = 'FAILED'
            """;

    private static final String FAILED_OUTBOX_PROGRAM =
            " AND c.program_id = :programId";

    private final JdbcClient jdbc;

    public ReportRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ProgramRef> findProgramBySlug(String slug) {
        return jdbc.sql("SELECT id, slug, currency_code FROM program WHERE slug = :slug")
                .param("slug", slug)
                .query((rs, rowNum) -> new ProgramRef(
                        rs.getLong("id"), rs.getString("slug"), rs.getString("currency_code")))
                .optional();
    }

    public List<ClickDay> clicksByDay(long programId, LocalDate fromDate, LocalDate toDateExclusive) {
        return jdbc.sql(CLICKS_BY_DAY)
                .param("programId", programId)
                .param("fromUtc", startOfDayUtc(fromDate))
                .param("toUtc", startOfDayUtc(toDateExclusive))
                .query((rs, rowNum) -> new ClickDay(
                        rs.getDate("day").toLocalDate(),
                        rs.getLong("initiated"),
                        rs.getLong("attributable")))
                .list();
    }

    public List<SalesDay> salesByDay(long programId, LocalDate fromDate, LocalDate toDateExclusive) {
        return jdbc.sql(SALES_BY_DAY)
                .param("programId", programId)
                .param("fromUtc", startOfDayUtc(fromDate))
                .param("toUtc", startOfDayUtc(toDateExclusive))
                .query((rs, rowNum) -> new SalesDay(
                        rs.getDate("day").toLocalDate(),
                        rs.getLong("conversions"),
                        rs.getLong("attributed_conversions"),
                        rs.getBigDecimal("attributed_sales_amount")))
                .list();
    }

    public List<PartnerSummaryRow> partnerLeaderboard(long programId) {
        return jdbc.sql(PARTNER_LEADERBOARD)
                .param("programId", programId)
                .query((rs, rowNum) -> new PartnerSummaryRow(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("slug"),
                        rs.getString("status"),
                        rs.getLong("clicks"),
                        rs.getLong("attributed_conversions"),
                        rs.getBigDecimal("attributed_sales_amount"),
                        rs.getBigDecimal("credited"),
                        rs.getBigDecimal("reversed"),
                        rs.getBigDecimal("net_owed")))
                .list();
    }

    public List<FailedOutboxRow> failedOutbox(Long programId) {
        String sql = FAILED_OUTBOX_BASE
                + (programId == null ? "" : FAILED_OUTBOX_PROGRAM)
                + " ORDER BY o.id DESC LIMIT 50";
        JdbcClient.StatementSpec statement = jdbc.sql(sql);
        if (programId != null) {
            statement = statement.param("programId", programId);
        }
        return statement
                .query((rs, rowNum) -> new FailedOutboxRow(
                        rs.getLong("id"),
                        rs.getString("event_type"),
                        rs.getLong("aggregate_id"),
                        rs.getString("status"),
                        rs.getInt("attempts"),
                        toInstant(rs.getObject("next_attempt_at", LocalDateTime.class)),
                        toInstant(rs.getObject("created_at", LocalDateTime.class)),
                        toInstant(rs.getObject("processed_at", LocalDateTime.class)),
                        rs.getString("last_error"),
                        Optional.ofNullable(rs.getObject("program_id"))
                                .map(value -> ((Number) value).longValue()).orElse(null),
                        rs.getString("order_ref")))
                .list();
    }

    private static LocalDateTime startOfDayUtc(LocalDate date) {
        return date.atStartOfDay();
    }

    private static java.time.Instant toInstant(LocalDateTime utc) {
        return utc == null ? null : utc.toInstant(ZoneOffset.UTC);
    }

    public record ProgramRef(long id, String slug, String currencyCode) {
    }

    public record ClickDay(LocalDate day, long initiated, long attributable) {
    }

    public record SalesDay(LocalDate day, long conversions, long attributedConversions,
                           BigDecimal attributedSalesAmount) {
    }

    public record PartnerSummaryRow(long id, String name, String slug, String status,
                                    long clicks, long attributedConversions,
                                    BigDecimal attributedSalesAmount, BigDecimal credited,
                                    BigDecimal reversed, BigDecimal netOwed) {
    }

    public record FailedOutboxRow(long id, String eventType, long aggregateId, String status,
                                  int attempts, java.time.Instant nextAttemptAt,
                                  java.time.Instant createdAt, java.time.Instant processedAt,
                                  String lastError, Long programId, String orderRef) {
    }
}
