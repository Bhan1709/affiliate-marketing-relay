package com.relay.attribution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.AfterEach;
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

import com.relay.MySqlTest;

@SpringBootTest
@AutoConfigureMockMvc
class ReversalControllerTest extends MySqlTest {

    // Ahead of the database clock so a freshly inserted outbox note is already due.
    private static final Instant WHEN = Instant.now().plus(Duration.ofHours(1));
    private static final String CLICK_ID = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private AttributionWorker worker;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(WHEN);
        clean();
        jdbc.sql("""
                INSERT INTO click
                  (click_id, program_id, partner_id, tracking_link_id, visitor_key,
                   destination_url, dedupe_bucket, occurred_at)
                VALUES
                  (:clickId, 1, 1, 1, :visitorKey, 'http://localhost:4173/jackets/alpine',
                   999999, :occurredAt)
                """)
                .param("clickId", CLICK_ID)
                .param("visitorKey", "b".repeat(64))
                .param("occurredAt", LocalDateTime.ofInstant(
                        WHEN.minusSeconds(86_400), ZoneOffset.UTC))
                .update();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    @Test
    void reversesTheSaleAndKeepsRepeatedRequestsIdempotent() throws Exception {
        mvc.perform(post("/api/v1/conversions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"program":"acme","eventType":"Online Sale","orderRef":"REV-1",
                                 "amount":180.00,"currency":"USD","clickId":"%s"}
                                """.formatted(CLICK_ID)))
                .andExpect(status().isAccepted());

        assertThat(worker.drain()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT status FROM conversion WHERE order_ref = 'REV-1'")
                .query(String.class).single()).isEqualTo("ATTRIBUTED");
        assertThat(jdbc.sql("SELECT SUM(amount) FROM action_ledger")
                .query(BigDecimal.class).single()).isEqualByComparingTo("14.40");

        String reversal = """
                {"program":"acme","eventType":"Online Sale","orderRef":"REV-1"}
                """;
        mvc.perform(post("/api/v1/conversions/reverse")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reversal))
                .andExpect(status().isNoContent());

        assertThat(jdbc.sql("SELECT status FROM conversion WHERE order_ref = 'REV-1'")
                .query(String.class).single()).isEqualTo("REVERSED");
        assertThat(jdbc.sql("SELECT COUNT(*) FROM action_ledger")
                .query(Long.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("SELECT SUM(amount) FROM action_ledger")
                .query(BigDecimal.class).single()).isEqualByComparingTo("0");

        mvc.perform(post("/api/v1/conversions/reverse")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reversal))
                .andExpect(status().isNoContent());

        assertThat(jdbc.sql("SELECT COUNT(*) FROM action_ledger")
                .query(Long.class).single()).isEqualTo(2);
    }

    @Test
    void rejectsAnUnknownConversionWithProblemJson() throws Exception {
        mvc.perform(post("/api/v1/conversions/reverse")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"program":"acme","eventType":"Online Sale","orderRef":"NOPE"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Unknown conversion 'NOPE'"));
    }

    private void clean() {
        jdbc.sql("DELETE FROM action_ledger").update();
        jdbc.sql("DELETE FROM attribution").update();
        jdbc.sql("DELETE FROM outbox_event").update();
        jdbc.sql("DELETE FROM conversion_item").update();
        jdbc.sql("DELETE FROM conversion").update();
        jdbc.sql("DELETE FROM click").update();
    }
}
