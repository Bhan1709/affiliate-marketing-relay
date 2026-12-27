package com.relay.attribution;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

@Repository
public class AttributionRepository {

    private static final String LOCK_CONVERSION = """
            SELECT c.id, c.order_ref, c.program_id, c.event_type_id, c.amount, c.currency,
                   c.click_id, c.visitor_key, c.status, c.occurred_at,
                   p.default_credit_policy, p.referral_window_days,
                   e.name AS event_type_name, e.payout_type, e.default_payout
            FROM conversion c
            JOIN program p ON p.id = c.program_id
            JOIN event_type e ON e.id = c.event_type_id
            WHERE c.id = :id
            FOR UPDATE
            """;

    private static final String FIND_CLICK_VISITOR_KEY = """
            SELECT visitor_key
            FROM click
            WHERE click_id = :clickId AND program_id = :programId
            """;

    private static final String FIND_CANDIDATE_CLICKS = """
            SELECT c.click_id, c.program_id, c.partner_id,
                   COALESCE(p.status = 'ACTIVE', 0) AS partner_active,
                   c.tracking_link_id, COALESCE(l.priority, 0) AS link_priority,
                   c.visitor_key, c.occurred_at, c.is_bot
            FROM click c
            LEFT JOIN partner p ON p.id = c.partner_id
            LEFT JOIN tracking_link l ON l.id = c.tracking_link_id
            WHERE c.click_id = :conversionClickId
               OR (c.program_id = :programId
                   AND c.visitor_key IS NOT NULL
                   AND c.visitor_key = :visitorKey)
            ORDER BY c.occurred_at, c.id
            """;

    private static final String FIND_CART_TOUCHES = """
            SELECT conv.click_id, conv.occurred_at
            FROM conversion conv
            JOIN event_type e ON e.id = conv.event_type_id
            LEFT JOIN click ck
              ON ck.click_id = conv.click_id AND ck.program_id = conv.program_id
            WHERE conv.program_id = :programId
              AND e.kind = 'CART'
              AND conv.click_id IS NOT NULL
              AND conv.occurred_at <= :saleAt
              AND (conv.click_id = :conversionClickId
                   OR (:visitorKey IS NOT NULL AND ck.visitor_key = :visitorKey))
            ORDER BY conv.occurred_at, conv.id
            """;

    private static final String MARK_ATTRIBUTED = """
            UPDATE conversion
            SET status = 'ATTRIBUTED', rejection_reason = NULL
            WHERE id = :id AND status = 'PENDING'
            """;

    private static final String MARK_REJECTED = """
            UPDATE conversion
            SET status = 'REJECTED', rejection_reason = :reason
            WHERE id = :id AND status = 'PENDING'
            """;

    private static final String INSERT_ATTRIBUTION = """
            INSERT INTO attribution
              (conversion_id, program_id, click_id, partner_id, policy,
               referral_window_days, payout_type, payout_value,
               commission_amount, commission_currency, decided_at, reason_json)
            VALUES
              (:conversionId, :programId, :clickId, :partnerId, :policy,
               :windowDays, :payoutType, :payoutValue,
               :commissionAmount, :currency, :decidedAt, :reasonJson)
            """;

    private static final String INSERT_CREDIT = """
            INSERT INTO action_ledger
              (program_id, partner_id, conversion_id, attribution_id,
               kind, amount, currency, occurred_at)
            VALUES
              (:programId, :partnerId, :conversionId, :attributionId,
               'CREDIT', :amount, :currency, :occurredAt)
            """;

    private static final String LOCK_CONVERSION_STATUS = """
            SELECT id, program_id, order_ref, status
            FROM conversion
            WHERE id = :id
            FOR UPDATE
            """;

    private static final String FIND_ATTRIBUTION_MONEY = """
            SELECT id, program_id, partner_id, commission_amount, commission_currency, decided_at
            FROM attribution
            WHERE conversion_id = :conversionId
            """;

    private static final String FIND_CONVERSION_ID_BY_ORDER = """
            SELECT id
            FROM conversion
            WHERE program_id = :programId
              AND event_type_id = :eventTypeId
              AND order_ref = :orderRef
            """;

    private static final String INSERT_REVERSAL = """
            INSERT INTO action_ledger
              (program_id, partner_id, conversion_id, attribution_id,
               kind, amount, currency, occurred_at)
            VALUES
              (:programId, :partnerId, :conversionId, :attributionId,
               'REVERSAL', :amount, :currency, :occurredAt)
            """;

    private static final String MARK_REVERSED = """
            UPDATE conversion
            SET status = 'REVERSED'
            WHERE id = :id AND status IN ('PENDING', 'ATTRIBUTED')
            """;

    private final JdbcClient jdbc;

    public AttributionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ConversionContext> lockConversionForAttribution(long id) {
        return jdbc.sql(LOCK_CONVERSION)
                .param("id", id)
                .query((rs, rowNum) -> {
                    LocalDateTime saleAt = rs.getObject("occurred_at", LocalDateTime.class);
                    return new ConversionContext(
                            rs.getLong("id"),
                            rs.getString("order_ref"),
                            rs.getLong("program_id"),
                            rs.getLong("event_type_id"),
                            rs.getBigDecimal("amount"),
                            rs.getString("currency"),
                            rs.getString("click_id"),
                            rs.getString("visitor_key"),
                            rs.getString("status"),
                            saleAt.toInstant(ZoneOffset.UTC),
                            CreditPolicy.valueOf(rs.getString("default_credit_policy")),
                            rs.getInt("referral_window_days"),
                            PayoutType.valueOf(rs.getString("payout_type")),
                            rs.getBigDecimal("default_payout"),
                            rs.getString("event_type_name"));
                })
                .optional();
    }

    public Optional<String> findClickVisitorKey(long programId, String clickId) {
        return jdbc.sql(FIND_CLICK_VISITOR_KEY)
                .param("clickId", clickId)
                .param("programId", programId)
                .query(String.class)
                .optional();
    }

    public List<ClickCandidate> findCandidates(long programId, String conversionClickId,
                                               String visitorKey) {
        return jdbc.sql(FIND_CANDIDATE_CLICKS)
                .param("conversionClickId", conversionClickId)
                .param("programId", programId)
                .param("visitorKey", visitorKey)
                .query((rs, rowNum) -> {
                    LocalDateTime clickedAt = rs.getObject("occurred_at", LocalDateTime.class);
                    return new ClickCandidate(
                            rs.getString("click_id"),
                            rs.getLong("program_id"),
                            rs.getLong("partner_id"),
                            rs.getBoolean("partner_active"),
                            rs.getLong("tracking_link_id"),
                            rs.getInt("link_priority"),
                            rs.getString("visitor_key"),
                            clickedAt.toInstant(ZoneOffset.UTC),
                            rs.getBoolean("is_bot"));
                })
                .list();
    }

    public List<CartTouch> findCartTouches(long programId, String conversionClickId,
                                           String visitorKey, Instant saleAt) {
        return jdbc.sql(FIND_CART_TOUCHES)
                .param("programId", programId)
                .param("conversionClickId", conversionClickId)
                .param("visitorKey", visitorKey)
                .param("saleAt", LocalDateTime.ofInstant(saleAt, ZoneOffset.UTC))
                .query((rs, rowNum) -> {
                    LocalDateTime at = rs.getObject("occurred_at", LocalDateTime.class);
                    return new CartTouch(rs.getString("click_id"), at.toInstant(ZoneOffset.UTC));
                })
                .list();
    }

    public int markAttributed(long conversionId) {
        return jdbc.sql(MARK_ATTRIBUTED)
                .param("id", conversionId)
                .update();
    }

    public int markRejected(long conversionId, String reason) {
        return jdbc.sql(MARK_REJECTED)
                .param("id", conversionId)
                .param("reason", reason)
                .update();
    }

    public long insertAttribution(ConversionContext conversion, AttributionDecision decision,
                                  LocalDateTime decidedAtUtc, String reasonJson) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql(INSERT_ATTRIBUTION)
                .param("conversionId", conversion.id())
                .param("programId", conversion.programId())
                .param("clickId", decision.winner().clickId())
                .param("partnerId", decision.winner().partnerId())
                .param("policy", decision.policy().name())
                .param("windowDays", decision.windowDays())
                .param("payoutType", decision.payoutType().name())
                .param("payoutValue", decision.payoutValue())
                .param("commissionAmount", decision.commissionAmount())
                .param("currency", conversion.currency())
                .param("decidedAt", decidedAtUtc)
                .param("reasonJson", reasonJson)
                .update(key);
        return key.getKey().longValue();
    }

    public void insertCredit(ConversionContext conversion, long partnerId, long attributionId,
                             BigDecimal amount, LocalDateTime occurredAtUtc) {
        jdbc.sql(INSERT_CREDIT)
                .param("programId", conversion.programId())
                .param("partnerId", partnerId)
                .param("conversionId", conversion.id())
                .param("attributionId", attributionId)
                .param("amount", amount)
                .param("currency", conversion.currency())
                .param("occurredAt", occurredAtUtc)
                .update();
    }

    public Optional<LockedConversion> lockConversionStatus(long conversionId) {
        return jdbc.sql(LOCK_CONVERSION_STATUS)
                .param("id", conversionId)
                .query((rs, rowNum) -> new LockedConversion(
                        rs.getLong("id"),
                        rs.getLong("program_id"),
                        rs.getString("order_ref"),
                        rs.getString("status")))
                .optional();
    }

    public Optional<AttributionMoney> findAttributionMoney(long conversionId) {
        return jdbc.sql(FIND_ATTRIBUTION_MONEY)
                .param("conversionId", conversionId)
                .query((rs, rowNum) -> new AttributionMoney(
                        rs.getLong("id"),
                        rs.getLong("program_id"),
                        rs.getLong("partner_id"),
                        rs.getBigDecimal("commission_amount"),
                        rs.getString("commission_currency"),
                        rs.getObject("decided_at", LocalDateTime.class)))
                .optional();
    }

    public void insertReversal(LockedConversion conversion, AttributionMoney money,
                               BigDecimal amount, LocalDateTime occurredAtUtc) {
        jdbc.sql(INSERT_REVERSAL)
                .param("programId", conversion.programId())
                .param("partnerId", money.partnerId())
                .param("conversionId", conversion.id())
                .param("attributionId", money.id())
                .param("amount", amount)
                .param("currency", money.commissionCurrency())
                .param("occurredAt", occurredAtUtc)
                .update();
    }

    public int markReversed(long conversionId) {
        return jdbc.sql(MARK_REVERSED)
                .param("id", conversionId)
                .update();
    }

    public Optional<Long> findConversionIdByOrder(long programId, long eventTypeId,
                                                  String orderRef) {
        return jdbc.sql(FIND_CONVERSION_ID_BY_ORDER)
                .param("programId", programId)
                .param("eventTypeId", eventTypeId)
                .param("orderRef", orderRef)
                .query(Long.class)
                .optional();
    }

    public record ConversionContext(
            long id,
            String orderRef,
            long programId,
            long eventTypeId,
            BigDecimal amount,
            String currency,
            String clickId,
            String visitorKey,
            String status,
            Instant saleAt,
            CreditPolicy policy,
            int windowDays,
            PayoutType payoutType,
            BigDecimal payoutValue,
            String eventTypeName) {
    }

    public record LockedConversion(long id, long programId, String orderRef, String status) {
    }

    public record AttributionMoney(
            long id,
            long programId,
            long partnerId,
            BigDecimal commissionAmount,
            String commissionCurrency,
            LocalDateTime decidedAtUtc) {
    }
}
