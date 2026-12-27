package com.relay.reporting;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

@Repository
public class ConversionQueryRepository {

    private static final String LIST_SELECT = """
            SELECT c.id, c.order_ref, c.amount, c.currency, c.status, c.rejection_reason,
                   c.source, c.click_id, c.occurred_at, c.received_at,
                   e.id AS event_type_id, e.name AS event_type_name, e.kind AS event_type_kind,
                   a.partner_id, p.name AS partner_name,
                   a.commission_amount, a.commission_currency
            FROM conversion c
            JOIN event_type e ON e.id = c.event_type_id
            LEFT JOIN attribution a ON a.conversion_id = c.id
            LEFT JOIN partner p ON p.id = a.partner_id
            """;

    private static final String DETAIL_SELECT = """
            SELECT c.id, c.program_id, p.slug AS program_slug, p.name AS program_name,
                   c.event_type_id, e.name AS event_type_name, e.kind AS event_type_kind,
                   c.order_ref, c.amount, c.currency, c.status, c.rejection_reason,
                   c.source, c.click_id, c.occurred_at, c.received_at
            FROM conversion c
            JOIN program p ON p.id = c.program_id
            JOIN event_type e ON e.id = c.event_type_id
            WHERE c.id = :id
            """;

    private static final String ITEMS_SELECT = """
            SELECT sku, quantity, price
            FROM conversion_item
            WHERE conversion_id = :id
            ORDER BY id
            """;

    private static final String ATTRIBUTION_SELECT = """
            SELECT a.id, a.click_id, a.partner_id, p.name AS partner_name, a.policy,
                   a.referral_window_days, a.payout_type, a.payout_value,
                   a.commission_amount, a.commission_currency, a.decided_at, a.reason_json
            FROM attribution a
            JOIN partner p ON p.id = a.partner_id
            WHERE a.conversion_id = :id
            """;

    private static final String LEDGER_SELECT = """
            SELECT id, kind, amount, currency, occurred_at, created_at
            FROM action_ledger
            WHERE conversion_id = :id
            ORDER BY id
            """;

    private static final String OUTBOX_SELECT = """
            SELECT id, event_type, status, attempts, next_attempt_at, processed_at,
                   created_at, last_error
            FROM outbox_event
            WHERE aggregate_id = :id
            ORDER BY id
            """;

    private final JdbcClient jdbc;

    public ConversionQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ProgramRef> findProgramBySlug(String slug) {
        return jdbc.sql("SELECT id, slug FROM program WHERE slug = :slug")
                .param("slug", slug)
                .query((rs, rowNum) -> new ProgramRef(rs.getLong("id"), rs.getString("slug")))
                .optional();
    }

    public long count(Filter filter) {
        String sql = "SELECT COUNT(*) FROM conversion c "
                + "LEFT JOIN attribution a ON a.conversion_id = c.id "
                + whereClause(filter);
        return bind(jdbc.sql(sql), filter).query(Long.class).single();
    }

    public List<ConversionRow> list(Filter filter) {
        String sql = LIST_SELECT + whereClause(filter)
                + " ORDER BY c.occurred_at DESC, c.id DESC LIMIT :limit OFFSET :offset";
        return bind(jdbc.sql(sql), filter)
                .param("limit", filter.pageSize())
                .param("offset", (long) (filter.page() - 1) * filter.pageSize())
                .query((rs, rowNum) -> new ConversionRow(
                        rs.getLong("id"),
                        rs.getString("order_ref"),
                        rs.getLong("event_type_id"),
                        rs.getString("event_type_name"),
                        rs.getString("event_type_kind"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency"),
                        rs.getString("status"),
                        rs.getString("rejection_reason"),
                        rs.getString("source"),
                        rs.getString("click_id"),
                        toInstant(rs.getObject("occurred_at", LocalDateTime.class)),
                        toInstant(rs.getObject("received_at", LocalDateTime.class)),
                        rs.getObject("partner_id", Long.class),
                        rs.getString("partner_name"),
                        rs.getBigDecimal("commission_amount"),
                        rs.getString("commission_currency")))
                .list();
    }

    private static String whereClause(Filter filter) {
        StringBuilder sql = new StringBuilder("WHERE c.program_id = :programId");
        if (filter.status() != null) {
            sql.append(" AND c.status = :status");
        }
        if (filter.eventTypeId() != null) {
            sql.append(" AND c.event_type_id = :eventTypeId");
        }
        if (filter.partnerId() != null) {
            sql.append(" AND a.partner_id = :partnerId");
        }
        if (filter.from() != null) {
            sql.append(" AND c.occurred_at >= :fromUtc");
        }
        if (filter.to() != null) {
            sql.append(" AND c.occurred_at < :toUtc");
        }
        if (filter.q() != null) {
            sql.append(" AND LOCATE(:orderQuery, c.order_ref) > 0");
        }
        return sql.toString();
    }

    private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec, Filter filter) {
        spec = spec.param("programId", filter.programId());
        if (filter.status() != null) {
            spec = spec.param("status", filter.status());
        }
        if (filter.eventTypeId() != null) {
            spec = spec.param("eventTypeId", filter.eventTypeId());
        }
        if (filter.partnerId() != null) {
            spec = spec.param("partnerId", filter.partnerId());
        }
        if (filter.from() != null) {
            spec = spec.param("fromUtc", filter.from().atStartOfDay());
        }
        if (filter.to() != null) {
            spec = spec.param("toUtc", filter.to().plusDays(1).atStartOfDay());
        }
        if (filter.q() != null) {
            spec = spec.param("orderQuery", filter.q());
        }
        return spec;
    }

    public Optional<DetailRow> findDetail(long id) {
        return jdbc.sql(DETAIL_SELECT)
                .param("id", id)
                .query((rs, rowNum) -> new DetailRow(
                        rs.getLong("id"),
                        rs.getLong("program_id"),
                        rs.getString("program_slug"),
                        rs.getString("program_name"),
                        rs.getLong("event_type_id"),
                        rs.getString("event_type_name"),
                        rs.getString("event_type_kind"),
                        rs.getString("order_ref"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency"),
                        rs.getString("status"),
                        rs.getString("rejection_reason"),
                        rs.getString("source"),
                        rs.getString("click_id"),
                        toInstant(rs.getObject("occurred_at", LocalDateTime.class)),
                        toInstant(rs.getObject("received_at", LocalDateTime.class))))
                .optional();
    }

    public List<ItemRow> findItems(long conversionId) {
        return jdbc.sql(ITEMS_SELECT)
                .param("id", conversionId)
                .query((rs, rowNum) -> new ItemRow(
                        rs.getString("sku"),
                        rs.getInt("quantity"),
                        rs.getBigDecimal("price")))
                .list();
    }

    public Optional<AttributionRow> findAttribution(long conversionId) {
        return jdbc.sql(ATTRIBUTION_SELECT)
                .param("id", conversionId)
                .query((rs, rowNum) -> new AttributionRow(
                        rs.getLong("id"),
                        rs.getString("click_id"),
                        rs.getLong("partner_id"),
                        rs.getString("partner_name"),
                        CreditPolicy.valueOf(rs.getString("policy")),
                        rs.getInt("referral_window_days"),
                        PayoutType.valueOf(rs.getString("payout_type")),
                        rs.getBigDecimal("payout_value"),
                        rs.getBigDecimal("commission_amount"),
                        rs.getString("commission_currency"),
                        toInstant(rs.getObject("decided_at", LocalDateTime.class)),
                        rs.getString("reason_json")))
                .optional();
    }

    public List<LedgerRow> findLedger(long conversionId) {
        return jdbc.sql(LEDGER_SELECT)
                .param("id", conversionId)
                .query((rs, rowNum) -> new LedgerRow(
                        rs.getLong("id"),
                        rs.getString("kind"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency"),
                        toInstant(rs.getObject("occurred_at", LocalDateTime.class)),
                        toInstant(rs.getObject("created_at", LocalDateTime.class))))
                .list();
    }

    public List<OutboxRow> findOutbox(long conversionId) {
        return jdbc.sql(OUTBOX_SELECT)
                .param("id", conversionId)
                .query((rs, rowNum) -> new OutboxRow(
                        rs.getLong("id"),
                        rs.getString("event_type"),
                        rs.getString("status"),
                        rs.getInt("attempts"),
                        toInstant(rs.getObject("next_attempt_at", LocalDateTime.class)),
                        toInstant(rs.getObject("processed_at", LocalDateTime.class)),
                        toInstant(rs.getObject("created_at", LocalDateTime.class)),
                        rs.getString("last_error")))
                .list();
    }

    private static Instant toInstant(LocalDateTime utc) {
        return utc == null ? null : utc.toInstant(ZoneOffset.UTC);
    }

    public record ProgramRef(long id, String slug) {
    }

    public record Filter(
            long programId, String status, Long eventTypeId, Long partnerId,
            LocalDate from, LocalDate to, String q, int page, int pageSize) {
    }

    public record ConversionRow(
            long id, String orderRef, long eventTypeId, String eventTypeName,
            String eventTypeKind, BigDecimal amount, String currency, String status,
            String rejectionReason, String source, String clickId, Instant occurredAt,
            Instant receivedAt, Long partnerId, String partnerName,
            BigDecimal commissionAmount, String commissionCurrency) {
    }

    public record DetailRow(
            long id, long programId, String programSlug, String programName,
            long eventTypeId, String eventTypeName, String eventTypeKind,
            String orderRef, BigDecimal amount, String currency, String status,
            String rejectionReason, String source, String clickId, Instant occurredAt,
            Instant receivedAt) {
    }

    public record ItemRow(String sku, int quantity, BigDecimal price) {
    }

    public record AttributionRow(
            long id, String clickId, long partnerId, String partnerName,
            CreditPolicy policy, int referralWindowDays, PayoutType payoutType,
            BigDecimal payoutValue, BigDecimal commissionAmount, String commissionCurrency,
            Instant decidedAt, String reasonJson) {
    }

    public record LedgerRow(long id, String kind, BigDecimal amount, String currency,
                            Instant occurredAt, Instant createdAt) {
    }

    public record OutboxRow(long id, String eventType, String status, int attempts,
                            Instant nextAttemptAt, Instant processedAt, Instant createdAt,
                            String lastError) {
    }
}
