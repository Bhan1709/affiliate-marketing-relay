package com.relay.catalog;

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

@Repository
public class CatalogAdminRepository {

    private static final String PROGRAM_COLUMNS = """
            id, name, slug, tracking_domain AS trackingDomain, site_domain AS siteDomain,
            referral_window_days AS referralWindowDays,
            default_credit_policy AS policy, currency_code AS currencyCode
            """;

    private static final String PARTNER_COLUMNS =
            "id, program_id AS programId, name, slug, status";

    private static final String EVENT_TYPE_COLUMNS = """
            id, program_id AS programId, name, kind,
            default_payout AS defaultPayout, payout_type AS payoutType,
            payout_currency AS payoutCurrency
            """;

    private final JdbcClient jdbc;

    public CatalogAdminRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ProgramRow> findPrograms() {
        return jdbc.sql("SELECT " + PROGRAM_COLUMNS + " FROM program ORDER BY id")
                .query(ProgramRow.class)
                .list();
    }

    public Optional<ProgramRow> findProgram(long id) {
        return jdbc.sql("SELECT " + PROGRAM_COLUMNS + " FROM program WHERE id = :id")
                .param("id", id)
                .query(ProgramRow.class)
                .optional();
    }

    public long insertProgram(String name, String slug, String trackingDomain, String siteDomain,
                              int referralWindowDays, CreditPolicy policy, String currencyCode) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO program
                  (name, slug, tracking_domain, site_domain,
                   referral_window_days, default_credit_policy, currency_code)
                VALUES
                  (:name, :slug, :trackingDomain, :siteDomain,
                   :referralWindowDays, :policy, :currencyCode)
                """)
                .param("name", name)
                .param("slug", slug)
                .param("trackingDomain", trackingDomain)
                .param("siteDomain", siteDomain)
                .param("referralWindowDays", referralWindowDays)
                .param("policy", policy.name())
                .param("currencyCode", currencyCode)
                .update(key);
        return key.getKey().longValue();
    }

    public int updateProgram(long id, String name, String trackingDomain, String siteDomain,
                             int referralWindowDays, CreditPolicy policy) {
        return jdbc.sql("""
                UPDATE program
                SET name = :name,
                    tracking_domain = :trackingDomain,
                    site_domain = :siteDomain,
                    referral_window_days = :referralWindowDays,
                    default_credit_policy = :policy
                WHERE id = :id
                """)
                .param("id", id)
                .param("name", name)
                .param("trackingDomain", trackingDomain)
                .param("siteDomain", siteDomain)
                .param("referralWindowDays", referralWindowDays)
                .param("policy", policy.name())
                .update();
    }

    public List<PartnerRow> findPartners(long programId) {
        return jdbc.sql("SELECT " + PARTNER_COLUMNS
                        + " FROM partner WHERE program_id = :programId ORDER BY id")
                .param("programId", programId)
                .query(PartnerRow.class)
                .list();
    }

    public Optional<PartnerRow> findPartner(long id) {
        return jdbc.sql("SELECT " + PARTNER_COLUMNS + " FROM partner WHERE id = :id")
                .param("id", id)
                .query(PartnerRow.class)
                .optional();
    }

    public boolean partnerSlugExists(long programId, String slug) {
        return jdbc.sql("SELECT COUNT(*) FROM partner WHERE program_id = :programId AND slug = :slug")
                .param("programId", programId)
                .param("slug", slug)
                .query(Long.class)
                .single() > 0;
    }

    public long insertPartner(long programId, String name, String slug, PartnerStatus status) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO partner (program_id, name, slug, status)
                VALUES (:programId, :name, :slug, :status)
                """)
                .param("programId", programId)
                .param("name", name)
                .param("slug", slug)
                .param("status", status.name())
                .update(key);
        return key.getKey().longValue();
    }

    public int updatePartner(long id, String name, PartnerStatus status) {
        return jdbc.sql("UPDATE partner SET name = :name, status = :status WHERE id = :id")
                .param("id", id)
                .param("name", name)
                .param("status", status.name())
                .update();
    }

    public List<EventTypeRow> findEventTypes(long programId) {
        return jdbc.sql("SELECT " + EVENT_TYPE_COLUMNS
                        + " FROM event_type WHERE program_id = :programId ORDER BY id")
                .param("programId", programId)
                .query(EventTypeRow.class)
                .list();
    }

    public Optional<EventTypeRow> findEventType(long id) {
        return jdbc.sql("SELECT " + EVENT_TYPE_COLUMNS + " FROM event_type WHERE id = :id")
                .param("id", id)
                .query(EventTypeRow.class)
                .optional();
    }

    public boolean eventTypeNameExists(long programId, String name, Long excludeId) {
        if (excludeId == null) {
            return jdbc.sql("""
                    SELECT COUNT(*) FROM event_type
                    WHERE program_id = :programId AND name = :name
                    """)
                    .param("programId", programId)
                    .param("name", name)
                    .query(Long.class)
                    .single() > 0;
        }
        return jdbc.sql("""
                SELECT COUNT(*) FROM event_type
                WHERE program_id = :programId AND name = :name AND id <> :excludeId
                """)
                .param("programId", programId)
                .param("name", name)
                .param("excludeId", excludeId)
                .query(Long.class)
                .single() > 0;
    }

    public long insertEventType(long programId, String name, EventKind kind, BigDecimal payout,
                                PayoutType payoutType, String payoutCurrency) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO event_type
                  (program_id, name, kind, default_payout, payout_type, payout_currency)
                VALUES
                  (:programId, :name, :kind, :payout, :payoutType, :payoutCurrency)
                """)
                .param("programId", programId)
                .param("name", name)
                .param("kind", kind.name())
                .param("payout", payout)
                .param("payoutType", payoutType.name())
                .param("payoutCurrency", payoutCurrency)
                .update(key);
        return key.getKey().longValue();
    }

    public int updateEventType(long id, String name, EventKind kind, BigDecimal payout,
                               PayoutType payoutType) {
        return jdbc.sql("""
                UPDATE event_type
                SET name = :name,
                    kind = :kind,
                    default_payout = :payout,
                    payout_type = :payoutType
                WHERE id = :id
                """)
                .param("id", id)
                .param("name", name)
                .param("kind", kind.name())
                .param("payout", payout)
                .param("payoutType", payoutType.name())
                .update();
    }

    public List<LinkRow> findLinks(long programId) {
        return jdbc.sql("""
                SELECT l.id, l.program_id, l.partner_id, p.name AS partner_name,
                       l.event_type_id, e.name AS event_type_name, l.token,
                       l.destination_url, l.campaign, l.priority, l.active, l.created_at
                FROM tracking_link l
                JOIN partner p ON p.id = l.partner_id
                JOIN event_type e ON e.id = l.event_type_id
                WHERE l.program_id = :programId
                ORDER BY l.id DESC
                """)
                .param("programId", programId)
                .query((rs, rowNum) -> new LinkRow(
                        rs.getLong("id"),
                        rs.getLong("program_id"),
                        rs.getLong("partner_id"),
                        rs.getString("partner_name"),
                        rs.getLong("event_type_id"),
                        rs.getString("event_type_name"),
                        rs.getString("token"),
                        rs.getString("destination_url"),
                        rs.getString("campaign"),
                        rs.getInt("priority"),
                        rs.getBoolean("active"),
                        toInstant(rs.getObject("created_at", LocalDateTime.class))))
                .list();
    }

    public boolean linkTokenExists(String token) {
        return jdbc.sql("SELECT COUNT(*) FROM tracking_link WHERE token = :token")
                .param("token", token)
                .query(Long.class)
                .single() > 0;
    }

    public long insertLink(long programId, long partnerId, long eventTypeId, String token,
                           String destinationUrl, String campaign, int priority) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO tracking_link
                  (program_id, partner_id, event_type_id, token, destination_url, campaign, priority)
                VALUES
                  (:programId, :partnerId, :eventTypeId, :token, :destinationUrl, :campaign, :priority)
                """)
                .param("programId", programId)
                .param("partnerId", partnerId)
                .param("eventTypeId", eventTypeId)
                .param("token", token)
                .param("destinationUrl", destinationUrl)
                .param("campaign", campaign)
                .param("priority", priority)
                .update(key);
        return key.getKey().longValue();
    }

    private static Instant toInstant(LocalDateTime utc) {
        return utc == null ? null : utc.toInstant(ZoneOffset.UTC);
    }

    public record ProgramRow(long id, String name, String slug, String trackingDomain,
                             String siteDomain, int referralWindowDays, CreditPolicy policy,
                             String currencyCode) {
    }

    public record PartnerRow(long id, long programId, String name, String slug,
                             PartnerStatus status) {
    }

    public record EventTypeRow(long id, long programId, String name, EventKind kind,
                               BigDecimal defaultPayout, PayoutType payoutType,
                               String payoutCurrency) {
    }

    public record LinkRow(long id, long programId, long partnerId, String partnerName,
                          long eventTypeId, String eventTypeName, String token,
                          String destinationUrl, String campaign, int priority,
                          boolean active, Instant createdAt) {
    }
}
