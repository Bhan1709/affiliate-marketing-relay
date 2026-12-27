package com.relay.catalog;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCatalogLookup implements CatalogLookup{
    private final JdbcClient jdbc;

    public JdbcCatalogLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Long> findProgramIdBySlug(String slug) {
        return jdbc.sql("SELECT id FROM program WHERE slug = :slug")
                .param("slug", slug)
                .query(Long.class)
                .optional();
    }

    @Override
    public Optional<Long> findEventTypeId(long programId, String eventTypeName) {
        return jdbc.sql("SELECT id FROM event_type WHERE program_id = :programId AND name = :name")
                .param("programId", programId)
                .param("name", eventTypeName)
                .query(Long.class)
                .optional();
    }

    @Override
    public boolean isRegisteredSiteDomain(String domain) {
        return jdbc.sql("SELECT COUNT(*) FROM program WHERE site_domain = :domain")
                .param("domain", domain)
                .query(Long.class)
                .single() > 0;
    }
}
