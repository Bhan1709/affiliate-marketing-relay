package com.relay.tag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.relay.MySqlTest;
import com.relay.click.VisitorKey;

@SpringBootTest
@AutoConfigureMockMvc
class PageloadControllerTest extends MySqlTest {

    private static final Instant WHEN = Instant.parse("2026-01-01T12:10:00Z");
    private static final String CLICK_ID = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";
    private static final String PAGE = "https://shop.acme.test/jackets?relaycid=" + CLICK_ID;
    private static final String ORIGIN = "https://shop.acme.test";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private VisitorKey visitorKeys;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void reset() {
        given(clock.instant()).willReturn(WHEN);
        jdbc.sql("DELETE FROM pageload").update();
        jdbc.sql("DELETE FROM click").update();
    }

    @Test
    void acceptsAPageloadAndAttributesTheClickItCameFrom() throws Exception {
        insertClick(CLICK_ID, 1);

        report("""
                {"program":"acme","clickId":"%s","visitorId":"profile-1",
                 "url":"%s","referer":"https://blog.example/review"}
                """.formatted(CLICK_ID, PAGE))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ORIGIN));

        assertThat(jdbc.sql("SELECT program_id FROM pageload").query(Long.class).single())
                .isEqualTo(1L);
        assertThat(jdbc.sql("SELECT click_id FROM pageload")
                .query((rs, rowNum) -> rs.getString(1)).single())
                .isEqualTo(CLICK_ID);
        assertThat(jdbc.sql("SELECT url FROM pageload").query(String.class).single())
                .isEqualTo(PAGE);
        assertThat(jdbc.sql("SELECT referer FROM pageload").query(String.class).single())
                .isEqualTo("https://blog.example/review");
        assertThat(jdbc.sql("SELECT visitor_key FROM pageload").query(String.class).single())
                .isEqualTo(visitorKeys.from("profile-1", null, null))
                .hasSize(64)
                .doesNotContain("profile-1");
        assertThat(jdbc.sql("SELECT occurred_at FROM pageload").query(LocalDateTime.class).single())
                .isEqualTo(LocalDateTime.of(2026, 1, 1, 12, 10));
        assertThat(attributableOf(CLICK_ID)).isEqualTo(1);
    }

    @Test
    void recordsAPageloadWithoutAClickId() throws Exception {
        report("""
                {"program":"acme","visitorId":"profile-2","url":"https://shop.acme.test/"}
                """)
                .andExpect(status().isNoContent());

        assertThat(count("pageload")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM pageload WHERE click_id IS NULL")
                .query(Long.class)
                .single())
                .isEqualTo(1);
    }

    @Test
    void recordsEveryPageloadButAttributesTheClickOnlyOnce() throws Exception {
        insertClick(CLICK_ID, 1);
        String body = """
                {"program":"acme","clickId":"%s","visitorId":"profile-1","url":"%s"}
                """.formatted(CLICK_ID, PAGE);

        report(body).andExpect(status().isNoContent());
        report(body).andExpect(status().isNoContent());

        assertThat(count("pageload")).isEqualTo(2);
        assertThat(attributableOf(CLICK_ID)).isEqualTo(1);
    }

    @Test
    void doesNotAttributeAClickFromAnotherProgram() throws Exception {
        insertBetaProgram();
        insertClick(CLICK_ID, 1);

        report("""
                {"program":"beta","clickId":"%s","visitorId":"profile-1",
                 "url":"https://shop.beta.test/"}
                """.formatted(CLICK_ID))
                .andExpect(status().isNoContent());

        long betaId = jdbc.sql("SELECT id FROM program WHERE slug = 'beta'")
                .query(Long.class).single();
        assertThat(jdbc.sql("SELECT program_id FROM pageload").query(Long.class).single())
                .isEqualTo(betaId);
        assertThat(attributableOf(CLICK_ID)).isZero();
    }

    @Test
    void rejectsAnUnknownProgram() throws Exception {
        report("""
                {"program":"no-such-program","visitorId":"profile-1",
                 "url":"https://shop.acme.test/"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Unknown program 'no-such-program'"));

        assertThat(count("pageload")).isZero();
    }

    @Test
    void rejectsAMalformedClickId() throws Exception {
        report("""
                {"program":"acme","clickId":"not-a-click-id","visitorId":"profile-1",
                 "url":"https://shop.acme.test/"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("clickId"));

        assertThat(count("pageload")).isZero();
    }

    @Test
    void rejectsAMissingUrl() throws Exception {
        report("""
                {"program":"acme","visitorId":"profile-1"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("url"));

        assertThat(count("pageload")).isZero();
    }

    private ResultActions report(String body) throws Exception {
        return mvc.perform(post("/api/v1/pageload")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void insertClick(String clickId, long programId) {
        jdbc.sql("""
                INSERT INTO click
                  (click_id, program_id, partner_id, tracking_link_id, visitor_key,
                   destination_url, dedupe_bucket, occurred_at)
                VALUES
                  (:clickId, :programId, 1, 1, 'hashed-visitor-for-test',
                   'https://shop.acme.test/landing', 1, :occurredAt)
                """)
                .param("clickId", clickId)
                .param("programId", programId)
                .param("occurredAt", LocalDateTime.of(2026, 1, 1, 12, 0))
                .update();
    }

    private void insertBetaProgram() {
        jdbc.sql("""
                INSERT INTO program
                  (name, slug, tracking_domain, site_domain, referral_window_days,
                   default_credit_policy, currency_code)
                VALUES
                  ('Beta Outdoors', 'beta', 'go.beta.test', 'shop.beta.test', 30, 'LAST_CLICK', 'USD')
                ON DUPLICATE KEY UPDATE name = 'Beta Outdoors'
                """).update();
    }

    private int attributableOf(String clickId) {
        return jdbc.sql("SELECT attributable FROM click WHERE click_id = :clickId")
                .param("clickId", clickId)
                .query((rs, rowNum) -> rs.getInt(1))
                .single();
    }

    private long count(String table) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table).query(Long.class).single();
    }
}
