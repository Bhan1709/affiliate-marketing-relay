package com.relay.attribution;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

@Repository
public class SimulationRepository {

    private final JdbcClient jdbc;

    public SimulationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ProgramInfo> findProgramBySlug(String slug) {
        return jdbc.sql("""
                SELECT id, default_credit_policy, referral_window_days, currency_code
                FROM program WHERE slug = :slug
                """)
                .param("slug", slug)
                .query((rs, rowNum) -> new ProgramInfo(
                        rs.getLong("id"),
                        CreditPolicy.valueOf(rs.getString("default_credit_policy")),
                        rs.getInt("referral_window_days"),
                        rs.getString("currency_code")))
                .optional();
    }

    public Optional<EventTypeInfo> findEventType(long programId, String name) {
        return jdbc.sql("""
                SELECT id, name, payout_type, default_payout, payout_currency
                FROM event_type
                WHERE program_id = :programId AND name = :name
                """)
                .param("programId", programId)
                .param("name", name)
                .query((rs, rowNum) -> new EventTypeInfo(
                        rs.getLong("id"),
                        rs.getString("name"),
                        PayoutType.valueOf(rs.getString("payout_type")),
                        rs.getBigDecimal("default_payout"),
                        rs.getString("payout_currency")))
                .optional();
    }

    public List<PartnerInfo> findPartners(long programId) {
        return jdbc.sql("""
                SELECT id, name, status = 'ACTIVE' AS active
                FROM partner WHERE program_id = :programId ORDER BY id
                """)
                .param("programId", programId)
                .query((rs, rowNum) -> new PartnerInfo(
                        rs.getLong("id"), rs.getString("name"), rs.getBoolean("active")))
                .list();
    }

    public record ProgramInfo(long id, CreditPolicy defaultPolicy, int referralWindowDays,
                              String currencyCode) {
    }

    public record EventTypeInfo(long id, String name, PayoutType payoutType,
                                BigDecimal defaultPayout, String payoutCurrency) {
    }

    public record PartnerInfo(long id, String name, boolean active) {
    }
}
