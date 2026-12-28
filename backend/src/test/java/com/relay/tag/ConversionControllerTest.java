package com.relay.tag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.relay.MySqlTest;
import com.relay.click.VisitorKey;

@SpringBootTest
@AutoConfigureMockMvc
public class ConversionControllerTest extends MySqlTest {
    private static final Instant WHEN = Instant.parse("2026-01-01T12:10:00Z");

    private static final String SALE = """
            {
              "program": "acme",
              "eventType": "Online Sale",
              "orderRef": "ORD-991",
              "amount": 180.00,
              "currency": "USD",
              "clickId": "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3",
              "items": [{"sku": "JACKET-ALPINE", "quantity": 1, "price": 180.00}]
            }
            """;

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
        jdbc.sql("DELETE FROM action_ledger").update();
        jdbc.sql("DELETE FROM attribution").update();
        jdbc.sql("DELETE FROM outbox_event").update();
        jdbc.sql("DELETE FROM conversion_item").update();
        jdbc.sql("DELETE FROM conversion").update();
    }

    @Test
    void acceptsANewSaleAndQueuesItForAttribution() throws Exception {
        report(SALE)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.orderRef").value("ORD-991"))
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(count("conversion")).isEqualTo(1);
        assertThat(count("conversion_item")).isEqualTo(1);
        assertThat(count("outbox_event")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT source FROM conversion").query(String.class).single())
                .isEqualTo("TAG");
        assertThat(jdbc.sql("SELECT event_type FROM outbox_event").query(String.class).single())
                .isEqualTo("CONVERSION_RECEIVED");
    }

    @Test
    void aServerSideReportCanDeclareItsSource() throws Exception {
        String serverSale = """
                {"program": "acme", "eventType": "Online Sale", "orderRef": "ORD-992",
                 "amount": 10.00, "currency": "USD", "source": "SERVER"}
                """;

        report(serverSale).andExpect(status().isAccepted());

        assertThat(jdbc.sql("SELECT source FROM conversion").query(String.class).single())
                .isEqualTo("SERVER");
    }

    @Test
    void rejectsAnUnknownSource() throws Exception {
        String bogusSource = """
                {"program": "acme", "eventType": "Online Sale", "orderRef": "ORD-993",
                 "amount": 10.00, "currency": "USD", "source": "CARRIER-PIGEON"}
                """;

        report(bogusSource).andExpect(status().isBadRequest());
    }

    @Test
    void aSecondReportOfTheSameOrderReturnsTheFirstConversion() throws Exception {
        report(SALE).andExpect(status().isAccepted());
        long id = jdbc.sql("SELECT id FROM conversion").query(Long.class).single();

        String retried = SALE.replace("180.00", "999.00");
        report(retried)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.orderRef").value("ORD-991"));

        assertThat(count("conversion")).isEqualTo(1);
        assertThat(count("conversion_item")).isEqualTo(1);
        assertThat(count("outbox_event")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT amount FROM conversion").query(BigDecimal.class).single())
                .isEqualByComparingTo("180.00");
    }

    @Test
    void reportsTheSameOrderForAnotherEventTypeAsANewSale() throws Exception {
        report(SALE).andExpect(status().isAccepted());
        String signup = """
                {"program": "acme", "eventType": "Newsletter Signup", "orderRef": "ORD-991",
                 "amount": 0.00, "currency": "USD"}
                """;

        report(signup).andExpect(status().isAccepted());

        assertThat(count("conversion")).isEqualTo(2);
        assertThat(count("conversion_item")).isEqualTo(1);
        assertThat(count("outbox_event")).isEqualTo(2);
    }

    @Test
    void rejectsANegativeAmount() throws Exception {
        String negative = """
                {"program": "acme", "eventType": "Online Sale", "orderRef": "ORD-2",
                 "amount": -1.00, "currency": "USD"}
                """;

        report(negative)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Invalid request"))
                .andExpect(jsonPath("$.errors[0].field").value("amount"));

        assertThat(count("conversion")).isZero();
    }

    @Test
    void rejectsAnUnknownCurrency() throws Exception {
        String unknown = """
                {"program": "acme", "eventType": "Online Sale", "orderRef": "ORD-3",
                 "amount": 10.00, "currency": "ZZZ"}
                """;

        report(unknown)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown currency 'ZZZ'"));

        assertThat(count("conversion")).isZero();
    }

    @Test
    void rejectsAnUnknownProgram() throws Exception {
        String unknown = """
                {"program": "no-such-program", "eventType": "Online Sale", "orderRef": "ORD-4",
                 "amount": 10.00, "currency": "USD"}
                """;

        report(unknown)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown program 'no-such-program'"));
    }

    @Test
    void rejectsAnUnknownEventType() throws Exception {
        String unknown = """
                {"program": "acme", "eventType": "Teleportation", "orderRef": "ORD-5",
                 "amount": 10.00, "currency": "USD"}
                """;

        report(unknown)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown event type 'Teleportation' for this program"));
    }

    @Test
    void storesASaleEvenWhenTheClickIdIsNotOneOfOurs() throws Exception {
        String unknownClick = SALE.replace(
                "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3", "01J8ZK3M4N5P6Q7R8S9T0V1W2Z.zzzzzz");

        report(unknownClick).andExpect(status().isAccepted());

        assertThat(jdbc.sql("SELECT click_id FROM conversion").query(String.class).single())
                .isEqualTo("01J8ZK3M4N5P6Q7R8S9T0V1W2Z.zzzzzz");
    }

    @Test
    void storesAHashedVisitorKeyButNeverTheRawVisitorId() throws Exception {
        String withVisitor = SALE.replace(
                "\"currency\": \"USD\",",
                "\"currency\": \"USD\", \"visitorId\": \"profile-from-the-shop\",");
        report(withVisitor).andExpect(status().isAccepted());

        String stored = jdbc.sql("SELECT visitor_key FROM conversion")
                .query(String.class)
                .single();

        assertThat(stored)
                .isEqualTo(visitorKeys.from("profile-from-the-shop", null, null))
                .hasSize(64)
                .doesNotContain("profile-from-the-shop");
    }

    @Test
    void defaultsTheOccurrenceTimeToTheServerClock() throws Exception {
        report(SALE).andExpect(status().isAccepted());

        LocalDateTime stored = jdbc.sql("SELECT occurred_at FROM conversion")
                .query(LocalDateTime.class)
                .single();

        assertThat(stored).isEqualTo(LocalDateTime.of(2026, 1, 1, 12, 10));
    }

    @Test
    void usesTheOccurredAtTheShopSent() throws Exception {
        String withTime = SALE.replace("\"currency\": \"USD\",",
                "\"currency\": \"USD\", \"occurredAt\": \"2025-12-31T23:55:00Z\",");

        report(withTime).andExpect(status().isAccepted());

        LocalDateTime stored = jdbc.sql("SELECT occurred_at FROM conversion")
                .query(LocalDateTime.class)
                .single();

        assertThat(stored).isEqualTo(LocalDateTime.of(2025, 12, 31, 23, 55));
    }

    private ResultActions report(String body) throws Exception {
        return mvc.perform(post("/api/v1/conversions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private long count(String table) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table).query(Long.class).single();
    }
}
