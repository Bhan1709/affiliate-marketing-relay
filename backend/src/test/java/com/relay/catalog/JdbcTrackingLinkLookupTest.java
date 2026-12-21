package com.relay.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

@SpringBootTest(properties =  "logging.level.org.springframework.jdbc.core=INFO")
@Testcontainers
public class JdbcTrackingLinkLookupTest {
    @Container
    @ServiceConnection
    static final MySQLContainer MYSQL = newMysql();

    // Defined separately to prevent the leaked closeable warning from the @Container field.
    private static MySQLContainer newMysql() {
        MySQLContainer container = new MySQLContainer("mysql:8.4");
        container.withDatabaseName("relay");
        container.withUsername("relay");
        container.withPassword("relaypw");
        return container;
    }

    @Autowired
    private TrackingLinkLookup lookup;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void findsTheSeededLink() {
        TrackingLink link = lookup.findActiveByToken("demoAcme0001").orElseThrow();

        assertThat(link.programId()).isEqualTo(1);
        assertThat(link.partnerId()).isEqualTo(1);
        assertThat(link.eventTypeId()).isEqualTo(1);
        assertThat(link.destinationUrl()).isEqualTo("https://example.com/jackets/alpine");
        assertThat(link.campaign()).isEqualTo("spring-launch");
    }

    @Test
    void returnsEmptyForAnUnknownToken() {
        assertThat(lookup.findActiveByToken("doesNotExist")).isEmpty();
    }

    @Test
    void ignoresAnInactiveLink() {
        jdbc.sql("""
                INSERT INTO tracking_link
                  (program_id, partner_id, event_type_id, token, destination_url, campaign, active)
                VALUES (1, 1, 1, 'demoAcmeOff1', 'https://example.com/off', NULL, 0)
                ON DUPLICATE KEY UPDATE active = 0
                """).update();

        assertThat(lookup.findActiveByToken("demoAcmeOff1")).isEmpty();
    }

    @Test
    void mapsAMissingCampaignToNull() {
        jdbc.sql("""
                INSERT INTO tracking_link
                  (program_id, partner_id, event_type_id, token, destination_url, campaign, active)
                VALUES (1, 1, 1, 'demoAcmeNoCa', 'https://example.com/none', NULL, 1)
                ON DUPLICATE KEY UPDATE active = 1
                """).update();

        assertThat(lookup.findActiveByToken("demoAcmeNoCa").orElseThrow().campaign()).isNull();
    }
}
