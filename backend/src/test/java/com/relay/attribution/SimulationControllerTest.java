package com.relay.attribution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import com.relay.MySqlTest;
import com.relay.TestTokens;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class SimulationControllerTest extends MySqlTest {

    private static final String URL = "/api/v1/simulations/attribution";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcClient jdbc;

    private String adminToken;
    private String viewerToken;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = TestTokens.adminToken(mvc, json);
        viewerToken = TestTokens.login(mvc, json, TestTokens.VIEWER, TestTokens.PASSWORD);
    }

    @Test
    void lastClickWinsAndExplainsWhy() throws Exception {
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(viewerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(twoClicks("")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributed").value(true))
                .andExpect(jsonPath("$.policy").value("LAST_CLICK"))
                .andExpect(jsonPath("$.windowDays").value(30))
                .andExpect(jsonPath("$.winner.clickId").value("click-b"))
                .andExpect(jsonPath("$.winner.partnerId").value(2))
                .andExpect(jsonPath("$.payoutType").value("PERCENT"))
                .andExpect(jsonPath("$.payoutValue").value(8.0))
                .andExpect(jsonPath("$.commissionAmount").value(16.0))
                .andExpect(jsonPath("$.reason.policy").value("LAST_CLICK"))
                .andExpect(jsonPath("$.reason.candidateCount").value(2))
                .andExpect(jsonPath("$.reason.winner.clickId").value("click-b"))
                .andExpect(jsonPath("$.reason.rejected.length()").value(1))
                .andExpect(jsonPath("$.reason.rejected[0].clickId").value("click-a"))
                .andExpect(jsonPath("$.reason.rejected[0].partnerId").value(1))
                .andExpect(jsonPath("$.reason.rejected[0].reason")
                        .value("SUPERSEDED_BY_LATER_CLICK"))
                .andExpect(jsonPath("$.reason.rejectionReason").doesNotExist())
                .andExpect(jsonPath("$.partnerNames['1']").value("Hiking Blog"))
                .andExpect(jsonPath("$.partnerNames['2']").value("Coupon Corner"));
    }

    @Test
    void firstClickOverrideAndFlatPayoutWork() throws Exception {
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(viewerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(twoClicks("""
                                ,"policy":"FIRST_CLICK","payoutType":"FLAT","payoutValue":12.50
                                """)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributed").value(true))
                .andExpect(jsonPath("$.policy").value("FIRST_CLICK"))
                .andExpect(jsonPath("$.winner.clickId").value("click-a"))
                .andExpect(jsonPath("$.winner.partnerId").value(1))
                .andExpect(jsonPath("$.payoutType").value("FLAT"))
                .andExpect(jsonPath("$.payoutValue").value(12.5))
                .andExpect(jsonPath("$.commissionAmount").value(12.5))
                .andExpect(jsonPath("$.reason.rejected[0].clickId").value("click-b"))
                .andExpect(jsonPath("$.reason.rejected[0].reason")
                        .value("SUPERSEDED_BY_EARLIER_CLICK"));
    }

    @Test
    void lastToCartUsesTheLatestCartTouch() throws Exception {
        String body = twoClicks("""
                ,"policy":"LAST_TO_CART"
                """).replace("\"clicks\": [", """
                "cartTouches":[
                  {"clickId":"click-a","occurredAt":"2026-02-10T10:30:00Z"},
                  {"clickId":"click-b","occurredAt":"2026-02-10T11:30:00Z"}
                ],
                "clicks":[""");
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributed").value(true))
                .andExpect(jsonPath("$.policy").value("LAST_TO_CART"))
                .andExpect(jsonPath("$.winner.clickId").value("click-b"))
                .andExpect(jsonPath("$.reason.rejected[0].reason")
                        .value("SUPERSEDED_BY_LATER_CART"));
    }

    @Test
    void explainsEveryRejectionWhenNoClickIsEligible() throws Exception {
        String body = """
                {
                  "program": "acme",
                  "eventType": "Online Sale",
                  "amount": 200.00,
                  "occurredAt": "2026-02-10T12:00:00Z",
                  "visitorId": "shopper-1",
                  "clicks": [
                    {"clickId": "bot", "partnerId": 1, "clickedAt": "2026-02-10T10:00:00Z",
                     "bot": true},
                    {"clickId": "paused", "partnerId": 1, "clickedAt": "2026-02-10T10:10:00Z",
                     "partnerActive": false},
                    {"clickId": "stale", "partnerId": 1, "clickedAt": "2025-12-01T10:00:00Z"},
                    {"clickId": "future", "partnerId": 1, "clickedAt": "2026-02-10T13:00:00Z"},
                    {"clickId": "stranger", "partnerId": 1, "clickedAt": "2026-02-10T10:20:00Z",
                     "visitorId": "someone-else"}
                  ]
                }
                """;
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributed").value(false))
                .andExpect(jsonPath("$.rejectionReason").value("NO_ELIGIBLE_CLICK"))
                .andExpect(jsonPath("$.winner").value(nullValue()))
                .andExpect(jsonPath("$.commissionAmount").value(0.0))
                .andExpect(jsonPath("$.reason.candidateCount").value(5))
                .andExpect(jsonPath("$.reason.rejectionReason").value("NO_ELIGIBLE_CLICK"))
                .andExpect(jsonPath("$.reason.rejected.length()").value(5))
                .andExpect(jsonPath("$.reason.rejected[0].reason").value("BOT_CLICK"))
                .andExpect(jsonPath("$.reason.rejected[1].reason").value("PARTNER_NOT_ACTIVE"))
                .andExpect(jsonPath("$.reason.rejected[2].reason")
                        .value("OUTSIDE_REFERRAL_WINDOW"))
                .andExpect(jsonPath("$.reason.rejected[3].reason")
                        .value("CLICK_AFTER_CONVERSION"))
                .andExpect(jsonPath("$.reason.rejected[4].reason").value("DIFFERENT_VISITOR"));
    }

    @Test
    void simulationNeverWritesToTheDatabase() throws Exception {
        long clicksBefore = jdbc.sql("SELECT COUNT(*) FROM click WHERE program_id = 1")
                .query(Long.class).single();
        long conversionsBefore = jdbc.sql("SELECT COUNT(*) FROM conversion WHERE program_id = 1")
                .query(Long.class).single();

        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(twoClicks("")))
                .andExpect(status().isOk());

        assertThat(jdbc.sql("SELECT COUNT(*) FROM click WHERE program_id = 1")
                .query(Long.class).single()).isEqualTo(clicksBefore);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM conversion WHERE program_id = 1")
                .query(Long.class).single()).isEqualTo(conversionsBefore);
    }

    @Test
    void validatesTheJourneyWithProblemJson() throws Exception {
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(twoClicks("""
                                ,"eventType":"Not A Real Event"
                                """)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail")
                        .value("Unknown event type 'Not A Real Event' for this program"));

        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(twoClicks("""
                                ,"payoutType":"PERCENT","payoutValue":150
                                """)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("A percentage payout must be between 0 and 100"));

        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"program":"acme","eventType":"Online Sale",
                                 "occurredAt":"2026-02-10T12:00:00Z",
                                 "clicks":[{"clickId":"x","partnerId":999,
                                            "clickedAt":"2026-02-10T10:00:00Z"}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Invalid request"));

        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"program":"acme","eventType":"Online Sale",
                                 "occurredAt":"2026-02-10T12:00:00Z"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("One or more fields are invalid"))
                .andExpect(jsonPath("$.errors[?(@.field == 'amount')]").isNotEmpty());
    }

    @Test
    void requiresALogin() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(twoClicks("")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    /** The base journey plus any extra top-level JSON fields spliced in before clicks. */
    private static String twoClicks(String extraFields) {
        return """
                {
                  "program": "acme",
                  "eventType": "Online Sale",
                  "amount": 200.00,
                  "occurredAt": "2026-02-10T12:00:00Z",
                  "visitorId": "shopper-1"%s,
                  "clicks": [
                    {"clickId": "click-a", "partnerId": 1, "clickedAt": "2026-02-10T10:00:00Z"},
                    {"clickId": "click-b", "partnerId": 2, "clickedAt": "2026-02-10T11:00:00Z"}
                  ]
                }
                """.formatted(extraFields);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
