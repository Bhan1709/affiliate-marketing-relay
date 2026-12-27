package com.relay.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.web.servlet.MockMvc;

import com.relay.MySqlTest;
import com.relay.TestTokens;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class ReportingApiTest extends MySqlTest {

    private static final String PROGRAM = "rt-report";
    private static final String CLICK_ALPHA = "rt-click-00000000000000000001";
    private static final String CLICK_BETA = "rt-click-00000000000000000002";
    private static final String CLICK_BOT = "rt-click-00000000000000000003";
    private static final String CLICK_TODAY = "rt-click-00000000000000000004";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcClient jdbc;

    private String adminToken;
    private String viewerToken;

    private long programId;
    private long alphaId;
    private long betaId;
    private long saleTypeId;
    private long signupTypeId;

    private LocalDate today;
    private LocalDateTime todayNoon;
    private LocalDateTime yesterdayNoon;

    private long attributedSaleToday;
    private long reversedSaleYesterday;
    private long rejectedSaleYesterday;

    @BeforeEach
    void setUp() throws Exception {
        cleanFixtures();
        adminToken = TestTokens.adminToken(mvc, json);
        viewerToken = TestTokens.login(mvc, json, TestTokens.VIEWER, TestTokens.PASSWORD);

        today = LocalDate.now(ZoneOffset.UTC);
        todayNoon = today.atTime(12, 0);
        yesterdayNoon = today.minusDays(1).atTime(12, 0);
        LocalDateTime twoDaysAgo = today.minusDays(2).atTime(12, 0);

        programId = insert("""
                INSERT INTO program
                  (name, slug, tracking_domain, site_domain, referral_window_days,
                   default_credit_policy, currency_code)
                VALUES ('Report Test', 'rt-report', 'go.rt.test', 'shop.rt.test', 30,
                        'LAST_CLICK', 'USD')
                """);
        alphaId = insert("""
                INSERT INTO partner (program_id, name, slug, status)
                VALUES (%d, 'Alpha Guides', 'alpha-guides', 'ACTIVE')
                """.formatted(programId));
        betaId = insert("""
                INSERT INTO partner (program_id, name, slug, status)
                VALUES (%d, 'Beta Deals', 'beta-deals', 'ACTIVE')
                """.formatted(programId));
        saleTypeId = insert("""
                INSERT INTO event_type
                  (program_id, name, kind, default_payout, payout_type, payout_currency)
                VALUES (%d, 'Online Sale', 'SALE', 10.0000, 'PERCENT', 'USD')
                """.formatted(programId));
        signupTypeId = insert("""
                INSERT INTO event_type
                  (program_id, name, kind, default_payout, payout_type, payout_currency)
                VALUES (%d, 'Newsletter Signup', 'LEAD', 5.0000, 'FLAT', 'USD')
                """.formatted(programId));
        long linkId = insert("""
                INSERT INTO tracking_link
                  (program_id, partner_id, event_type_id, token, destination_url, campaign, priority)
                VALUES (%d, %d, %d, 'rtLink000001', 'https://shop.rt.test/landing', 'report', 1)
                """.formatted(programId, alphaId, saleTypeId));

        // Yesterday: two real clicks for Alpha, one bot click, one Beta click.
        insertClick(CLICK_ALPHA, alphaId, linkId, "a".repeat(64), yesterdayNoon, false, 1);
        insertClick(CLICK_TODAY, alphaId, linkId, "b".repeat(64), todayNoon, false, 0);
        insertClick(CLICK_BETA, betaId, linkId, "c".repeat(64), yesterdayNoon, false, 0);
        insertClick(CLICK_BOT, alphaId, linkId, "d".repeat(64), twoDaysAgo, true, 0);

        attributedSaleToday = insertConversion(
                saleTypeId, "RT-1001", "200.0000", CLICK_ALPHA, "ATTRIBUTED", null, todayNoon);
        insertItem(attributedSaleToday, "JKT-ALPINE", 2, "100.0000");
        long attrToday = insertAttribution(
                attributedSaleToday, CLICK_ALPHA, alphaId, "20.0000", todayNoon);
        insertLedger(alphaId, attributedSaleToday, attrToday, "CREDIT", "20.0000", todayNoon);

        reversedSaleYesterday = insertConversion(
                saleTypeId, "RT-1002", "100.0000", CLICK_ALPHA, "REVERSED", null, yesterdayNoon);
        long attrReversed = insertAttribution(
                reversedSaleYesterday, CLICK_ALPHA, alphaId, "10.0000", yesterdayNoon);
        insertLedger(alphaId, reversedSaleYesterday, attrReversed, "CREDIT", "10.0000",
                yesterdayNoon);
        insertLedger(alphaId, reversedSaleYesterday, attrReversed, "REVERSAL", "-10.0000",
                yesterdayNoon.plusHours(1));

        rejectedSaleYesterday = insertConversion(
                saleTypeId, "RT-2001", "50.0000", null, "REJECTED",
                "NO_ELIGIBLE_CLICK", yesterdayNoon);

        long signupToday = insertConversion(
                signupTypeId, "RT-3001", "0.0000", null, "PENDING", null, todayNoon);

        long betaSaleToday = insertConversion(
                saleTypeId, "RT-1003", "80.0000", CLICK_BETA, "ATTRIBUTED", null, todayNoon);
        long attrBeta = insertAttribution(
                betaSaleToday, CLICK_BETA, betaId, "8.0000", todayNoon);
        insertLedger(betaId, betaSaleToday, attrBeta, "CREDIT", "8.0000", todayNoon);

        // One FAILED outbox note and one DONE note.
        jdbc.sql("""
                INSERT INTO outbox_event
                  (event_type, aggregate_id, status, attempts, processed_at, last_error)
                VALUES ('CONVERSION_RECEIVED', :id, 'FAILED', 5, :at, 'database said no')
                """).param("id", attributedSaleToday).param("at", todayNoon).update();
        jdbc.sql("""
                INSERT INTO outbox_event
                  (event_type, aggregate_id, status, attempts, processed_at)
                VALUES ('CONVERSION_RECEIVED', :id, 'DONE', 1, :at)
                """).param("id", signupToday).param("at", todayNoon).update();
    }

    @AfterEach
    void tearDown() {
        cleanFixtures();
    }

    // --- efficacy ---------------------------------------------------------

    @Test
    void efficacyReportsClicksSalesAndTotalsPerDay() throws Exception {
        mvc.perform(get("/api/v1/reports/efficacy").param("program", PROGRAM).param("days", "3")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.program").value(PROGRAM))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.from").value(today.minusDays(2).toString()))
                .andExpect(jsonPath("$.to").value(today.toString()))
                .andExpect(jsonPath("$.days.length()").value(3))
                .andExpect(jsonPath("$.days[0].date").value(today.minusDays(2).toString()))
                .andExpect(jsonPath("$.days[0].initiated").value(0))
                .andExpect(jsonPath("$.days[0].efficacy").value(nullValue()))
                .andExpect(jsonPath("$.days[1].date").value(today.minusDays(1).toString()))
                .andExpect(jsonPath("$.days[1].initiated").value(2))
                .andExpect(jsonPath("$.days[1].attributable").value(1))
                .andExpect(jsonPath("$.days[1].efficacy").value(0.5))
                .andExpect(jsonPath("$.days[1].conversions").value(2))
                .andExpect(jsonPath("$.days[1].attributedConversions").value(1))
                .andExpect(jsonPath("$.days[1].attributedSalesAmount").value(100.0))
                .andExpect(jsonPath("$.days[2].date").value(today.toString()))
                .andExpect(jsonPath("$.days[2].initiated").value(1))
                .andExpect(jsonPath("$.days[2].attributable").value(0))
                .andExpect(jsonPath("$.days[2].efficacy").value(0.0))
                .andExpect(jsonPath("$.days[2].conversions").value(3))
                .andExpect(jsonPath("$.days[2].attributedConversions").value(2))
                .andExpect(jsonPath("$.days[2].attributedSalesAmount").value(280.0))
                .andExpect(jsonPath("$.totals.initiated").value(3))
                .andExpect(jsonPath("$.totals.attributable").value(1))
                .andExpect(jsonPath("$.totals.efficacy").value(0.3333))
                .andExpect(jsonPath("$.totals.conversions").value(5))
                .andExpect(jsonPath("$.totals.attributedConversions").value(3))
                .andExpect(jsonPath("$.totals.attributedSalesAmount").value(380.0));
    }

    @Test
    void efficacyValidatesTheWindowAndProgram() throws Exception {
        mvc.perform(get("/api/v1/reports/efficacy").param("program", PROGRAM).param("days", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(
                        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("days must be between 1 and 90"));

        mvc.perform(get("/api/v1/reports/efficacy").param("program", PROGRAM).param("days", "91")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/reports/efficacy").param("program", "nope")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Unknown program 'nope'"));
    }

    // --- partner leaderboard ---------------------------------------------

    @Test
    void partnerLeaderboardSumsClicksSalesAndWhatIsOwed() throws Exception {
        mvc.perform(get("/api/v1/reports/partners").param("program", PROGRAM)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.program").value(PROGRAM))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.partners.length()").value(2))
                // Ordered by net owed: Alpha 20.00, Beta 8.00.
                .andExpect(jsonPath("$.partners[0].name").value("Alpha Guides"))
                .andExpect(jsonPath("$.partners[0].clicks").value(2))
                .andExpect(jsonPath("$.partners[0].attributedConversions").value(2))
                .andExpect(jsonPath("$.partners[0].attributedSalesAmount").value(300.0))
                .andExpect(jsonPath("$.partners[0].credited").value(30.0))
                .andExpect(jsonPath("$.partners[0].reversed").value(-10.0))
                .andExpect(jsonPath("$.partners[0].netOwed").value(20.0))
                .andExpect(jsonPath("$.partners[1].name").value("Beta Deals"))
                .andExpect(jsonPath("$.partners[1].clicks").value(1))
                .andExpect(jsonPath("$.partners[1].attributedConversions").value(1))
                .andExpect(jsonPath("$.partners[1].attributedSalesAmount").value(80.0))
                .andExpect(jsonPath("$.partners[1].credited").value(8.0))
                .andExpect(jsonPath("$.partners[1].reversed").value(0.0))
                .andExpect(jsonPath("$.partners[1].netOwed").value(8.0))
                .andExpect(jsonPath("$.totalNetOwed").value(28.0));
    }

    // --- failed outbox ----------------------------------------------------

    @Test
    void failedOutboxListsOnlyFailedNotesForTheProgram() throws Exception {
        mvc.perform(get("/api/v1/outbox/failed").param("program", PROGRAM)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].aggregateId").value(attributedSaleToday))
                .andExpect(jsonPath("$[0].orderRef").value("RT-1001"))
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(jsonPath("$[0].attempts").value(5))
                .andExpect(jsonPath("$[0].lastError").value("database said no"))
                .andExpect(jsonPath("$[0].failedAt").doesNotExist());

        // The note also shows on the conversion detail.
        mvc.perform(get("/api/v1/conversions/{id}", attributedSaleToday)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outbox.length()").value(1))
                .andExpect(jsonPath("$.outbox[0].status").value("FAILED"))
                .andExpect(jsonPath("$.outbox[0].lastError").value("database said no"));
    }

    // --- conversion list --------------------------------------------------

    @Test
    void conversionListFiltersAndPaginates() throws Exception {
        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(20))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items.length()").value(5))
                // Newest first: today's three (latest id first), then yesterday's two.
                .andExpect(jsonPath("$.items[0].occurredAt").value(todayNoon.toInstant(ZoneOffset.UTC)
                        .toString()))
                .andExpect(jsonPath("$.items[0].orderRef").value("RT-1003"))
                .andExpect(jsonPath("$.items[1].orderRef").value("RT-3001"));

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("status", "rejected")
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].orderRef").value("RT-2001"))
                .andExpect(jsonPath("$.items[0].rejectionReason").value("NO_ELIGIBLE_CLICK"))
                .andExpect(jsonPath("$.items[0].partnerName").value(nullValue()));

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("partnerId", String.valueOf(betaId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].orderRef").value("RT-1003"))
                .andExpect(jsonPath("$.items[0].partnerName").value("Beta Deals"))
                .andExpect(jsonPath("$.items[0].commissionAmount").value(8.0));

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("eventTypeId", String.valueOf(signupTypeId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].orderRef").value("RT-3001"))
                .andExpect(jsonPath("$.items[0].eventTypeName").value("Newsletter Signup"));

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM).param("q", "2001")
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].orderRef").value("RT-2001"));

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("from", today.toString()).param("to", today.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].orderRef").value("RT-1003"))
                .andExpect(jsonPath("$.items[2].orderRef").value("RT-1001"));

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("page", "2").param("pageSize", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].orderRef").value("RT-1001"))
                .andExpect(jsonPath("$.items[1].orderRef").value("RT-2001"));
    }

    @Test
    void conversionListRejectsBadFiltersWithProblemJson() throws Exception {
        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("status", "SOMETHING")
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(
                        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail")
                        .value("Unknown conversion status 'SOMETHING'"));

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("from", today.toString())
                        .param("to", today.minusDays(1).toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("from must be on or before to"));

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("pageSize", "500")
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/conversions").param("program", "missing")
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/conversions").param("program", PROGRAM)
                        .param("from", "not-a-date")
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(
                        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON));
    }

    // --- conversion detail ------------------------------------------------

    @Test
    void conversionDetailIncludesTheWhyDataItemsLedgerAndOutbox() throws Exception {
        mvc.perform(get("/api/v1/conversions/{id}", attributedSaleToday)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(attributedSaleToday))
                .andExpect(jsonPath("$.program").value(PROGRAM))
                .andExpect(jsonPath("$.programName").value("Report Test"))
                .andExpect(jsonPath("$.eventTypeName").value("Online Sale"))
                .andExpect(jsonPath("$.eventTypeKind").value("SALE"))
                .andExpect(jsonPath("$.orderRef").value("RT-1001"))
                .andExpect(jsonPath("$.amount").value(200.0))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.status").value("ATTRIBUTED"))
                .andExpect(jsonPath("$.source").value("SERVER"))
                .andExpect(jsonPath("$.attribution.partnerName").value("Alpha Guides"))
                .andExpect(jsonPath("$.attribution.clickId").value(CLICK_ALPHA))
                .andExpect(jsonPath("$.attribution.policy").value("LAST_CLICK"))
                .andExpect(jsonPath("$.attribution.payoutType").value("PERCENT"))
                .andExpect(jsonPath("$.attribution.payoutValue").value(10.0))
                .andExpect(jsonPath("$.attribution.commissionAmount").value(20.0))
                .andExpect(jsonPath("$.attribution.commissionCurrency").value("USD"))
                .andExpect(jsonPath("$.attribution.reason.policy").value("LAST_CLICK"))
                .andExpect(jsonPath("$.attribution.reason.windowDays").value(30))
                .andExpect(jsonPath("$.attribution.reason.candidateCount").value(1))
                .andExpect(jsonPath("$.attribution.reason.winner.clickId").value(CLICK_ALPHA))
                .andExpect(jsonPath("$.attribution.reason.winner.partnerId").value(alphaId))
                .andExpect(jsonPath("$.attribution.reason.rejected.length()").value(0))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].sku").value("JKT-ALPINE"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].price").value(100.0))
                .andExpect(jsonPath("$.ledger.length()").value(1))
                .andExpect(jsonPath("$.ledger[0].kind").value("CREDIT"))
                .andExpect(jsonPath("$.ledger[0].amount").value(20.0))
                .andExpect(jsonPath("$.outbox.length()").value(1));

        // A rejected sale still has a detail: no attribution, no ledger, reason on the row.
        mvc.perform(get("/api/v1/conversions/{id}", rejectedSaleYesterday)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("NO_ELIGIBLE_CLICK"))
                .andExpect(jsonPath("$.attribution").value(nullValue()))
                .andExpect(jsonPath("$.ledger.length()").value(0))
                .andExpect(jsonPath("$.outbox.length()").value(0));

        // A reversed sale keeps both ledger rows so the history is auditable.
        mvc.perform(get("/api/v1/conversions/{id}", reversedSaleYesterday)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED"))
                .andExpect(jsonPath("$.ledger.length()").value(2))
                .andExpect(jsonPath("$.ledger[0].kind").value("CREDIT"))
                .andExpect(jsonPath("$.ledger[1].kind").value("REVERSAL"))
                .andExpect(jsonPath("$.ledger[1].amount").value(-10.0));
    }

    @Test
    void conversionDetailReturnsNotFoundForAnUnknownId() throws Exception {
        mvc.perform(get("/api/v1/conversions/{id}", 999_999_999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(viewerToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(
                        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Conversion 999999999 not found"));
    }

    @Test
    void reportEndpointsRequireALogin() throws Exception {
        for (String path : new String[] {
                "/api/v1/reports/efficacy?program=" + PROGRAM,
                "/api/v1/reports/partners?program=" + PROGRAM,
                "/api/v1/outbox/failed",
                "/api/v1/conversions?program=" + PROGRAM,
                "/api/v1/conversions/" + attributedSaleToday}) {
            mvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(
                            org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON));
        }
    }

    @Test
    void aFailedOutboxNoteShowsItsErrorMessageOnTheDashboardList() throws Exception {
        mvc.perform(get("/api/v1/outbox/failed")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.aggregateId == " + attributedSaleToday
                        + ")].lastError")
                        .value(org.hamcrest.Matchers.hasItem("database said no")));
        assertThat(jdbc.sql("SELECT COUNT(*) FROM outbox_event WHERE status = 'FAILED'")
                .query(Long.class).single()).isGreaterThanOrEqualTo(1);
    }

    // --- fixture helpers --------------------------------------------------

    private long insert(String sql) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql(sql).update(key);
        return key.getKey().longValue();
    }

    private void insertClick(String clickId, long partnerId, long linkId, String visitorKey,
                             LocalDateTime occurredAt, boolean bot, int attributable) {
        jdbc.sql("""
                INSERT INTO click
                  (click_id, program_id, partner_id, tracking_link_id, visitor_key,
                   destination_url, is_bot, attributable, dedupe_bucket, occurred_at)
                VALUES (:clickId, :programId, :partnerId, :linkId, :visitorKey,
                        'https://shop.rt.test/landing', :bot, :attributable, :bucket, :at)
                """)
                .param("clickId", clickId)
                .param("programId", programId)
                .param("partnerId", partnerId)
                .param("linkId", linkId)
                .param("visitorKey", visitorKey)
                .param("bot", bot)
                .param("attributable", attributable)
                .param("bucket", occurredAt.toEpochSecond(ZoneOffset.UTC) / 1800)
                .param("at", occurredAt)
                .update();
    }

    private long insertConversion(long eventTypeId, String orderRef, String amount,
                                  String clickId, String status, String rejectionReason,
                                  LocalDateTime occurredAt) {
        return insert("""
                INSERT INTO conversion
                  (program_id, event_type_id, order_ref, amount, currency, click_id,
                   source, status, rejection_reason, occurred_at, received_at)
                VALUES (%d, %d, '%s', %s, 'USD', %s, 'SERVER', '%s', %s, '%s', '%s')
                """.formatted(
                programId, eventTypeId, orderRef, amount,
                clickId == null ? "NULL" : "'" + clickId + "'",
                status,
                rejectionReason == null ? "NULL" : "'" + rejectionReason + "'",
                occurredAt, occurredAt));
    }

    private void insertItem(long conversionId, String sku, int quantity, String price) {
        jdbc.sql("""
                INSERT INTO conversion_item (conversion_id, sku, quantity, price)
                VALUES (:id, :sku, :quantity, :price)
                """)
                .param("id", conversionId).param("sku", sku)
                .param("quantity", quantity).param("price", new BigDecimal(price))
                .update();
    }

    private long insertAttribution(long conversionId, String clickId, long partnerId,
                                   String commission, LocalDateTime decidedAt) {
        return insert("""
                INSERT INTO attribution
                  (conversion_id, program_id, click_id, partner_id, policy, referral_window_days,
                   payout_type, payout_value, commission_amount, commission_currency,
                   decided_at, reason_json)
                VALUES (%d, %d, '%s', %d, 'LAST_CLICK', 30, 'PERCENT', 10.0000, %s, 'USD',
                        '%s', '{"policy":"LAST_CLICK","windowDays":30,"candidateCount":1,"winner":{"clickId":"%s","partnerId":%d},"rejected":[]}')
                """.formatted(conversionId, programId, clickId, partnerId, commission,
                decidedAt, clickId, partnerId));
    }

    private void insertLedger(long partnerId, long conversionId, long attributionId,
                              String kind, String amount, LocalDateTime occurredAt) {
        jdbc.sql("""
                INSERT INTO action_ledger
                  (program_id, partner_id, conversion_id, attribution_id, kind, amount,
                   currency, occurred_at)
                VALUES (:programId, :partnerId, :conversionId, :attributionId, :kind, :amount,
                        'USD', :at)
                """)
                .param("programId", programId).param("partnerId", partnerId)
                .param("conversionId", conversionId).param("attributionId", attributionId)
                .param("kind", kind).param("amount", new BigDecimal(amount))
                .param("at", occurredAt)
                .update();
    }

    private void cleanFixtures() {
        String ids = "SELECT id FROM conversion WHERE program_id = " + programId;
        Long existing = jdbc.sql("SELECT id FROM program WHERE slug = :slug")
                .param("slug", PROGRAM).query(Long.class).optional().orElse(null);
        if (existing == null) {
            return;
        }
        programId = existing;
        jdbc.sql("DELETE FROM action_ledger WHERE conversion_id IN (" + ids + ")").update();
        jdbc.sql("DELETE FROM attribution WHERE program_id = :programId")
                .param("programId", programId).update();
        jdbc.sql("DELETE FROM conversion_item WHERE conversion_id IN (" + ids + ")").update();
        jdbc.sql("DELETE FROM outbox_event WHERE aggregate_id IN (" + ids + ")").update();
        jdbc.sql("DELETE FROM pageload WHERE program_id = :programId")
                .param("programId", programId).update();
        jdbc.sql("DELETE FROM conversion WHERE program_id = :programId")
                .param("programId", programId).update();
        jdbc.sql("DELETE FROM click WHERE program_id = :programId")
                .param("programId", programId).update();
        jdbc.sql("DELETE FROM tracking_link WHERE program_id = :programId")
                .param("programId", programId).update();
        jdbc.sql("DELETE FROM event_type WHERE program_id = :programId")
                .param("programId", programId).update();
        jdbc.sql("DELETE FROM partner WHERE program_id = :programId")
                .param("programId", programId).update();
        jdbc.sql("DELETE FROM program WHERE id = :programId")
                .param("programId", programId).update();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
