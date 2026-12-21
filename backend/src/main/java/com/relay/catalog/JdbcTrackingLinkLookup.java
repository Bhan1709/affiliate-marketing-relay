package com.relay.catalog;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class JdbcTrackingLinkLookup implements TrackingLinkLookup {
    private static final String FIND_ACTIVE_BY_TOKEN = """
            SELECT id, program_id, partner_id, event_type_id, destination_url, campaign
            FROM tracking_link
            WHERE token = :token AND active = 1
            """;

    private final JdbcClient jdbc;

    public JdbcTrackingLinkLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<TrackingLink> findActiveByToken(String token) {
        return jdbc.sql(FIND_ACTIVE_BY_TOKEN)
                .param("token", token)
                .query((rs, rowNum) -> new TrackingLink(
                        rs.getLong("id"),
                        rs.getLong("program_id"),
                        rs.getLong("partner_id"),
                        rs.getLong("event_type_id"),
                        rs.getString("destination_url"),
                        rs.getString("campaign")))
                .optional();
    }
}
