package com.relay.attribution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.relay.MySqlTest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

@SpringBootTest
class AttributionWorkerTest extends MySqlTest {

    private static final Instant WHEN = Instant.parse("2026-01-01T12:00:00Z");
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final String VISITOR = "a".repeat(64);

    @Autowired
    private AttributionWorker worker;

    @Autowired
    private ConversionReversal reversals;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ObjectMapper json;

    @MockitoBean
    private Clock clock;

    private final List<Long> programIds = new ArrayList<>();
    private final List<Long> outboxIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(WHEN);
    }

    @AfterEach
    void cleanUp() {
        for (Long outboxId : outboxIds) {
            jdbc.sql("DELETE FROM outbox_event WHERE id = :id")
                    .param("id", outboxId).update();
        }
        outboxIds.clear();
        for (Long programId : programIds) {
            jdbc.sql("""
                    DELETE l FROM action_ledger l
                    JOIN conversion c ON c.id = l.conversion_id
                    WHERE c.program_id = :programId
                    """).param("programId", programId).update();
            jdbc.sql("DELETE FROM attribution WHERE program_id = :programId")
                    .param("programId", programId).update();
            jdbc.sql("""
                    DELETE o FROM outbox_event o
                    JOIN conversion c ON c.id = o.aggregate_id
                    WHERE c.program_id = :programId
                    """).param("programId", programId).update();
            jdbc.sql("""
                    DELETE i FROM conversion_item i
                    JOIN conversion c ON c.id = i.conversion_id
                    WHERE c.program_id = :programId
                    """).param("programId", programId).update();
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
        programIds.clear();
    }

    @Test
    void attributesTheSaleAndWritesOneCreditInTheLedger() {
        Fixture fixture = fixture(CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        String clickId = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";
        insertClick(fixture, clickId, VISITOR, WHEN.minusSeconds(86_400), false);
        long conversionId = insertConversion(fixture, fixture.saleEventId(), "ORD-1",
                new BigDecimal("180.00"), clickId, null, WHEN);
        insertOutbox(conversionId, ConversionAttributionHandler.EVENT_TYPE, WHEN);

        assertThat(worker.drain()).isEqualTo(1);

        assertThat(scalar("SELECT status FROM conversion WHERE id = :id", conversionId))
                .isEqualTo("ATTRIBUTED");
        assertThat(scalar("SELECT rejection_reason FROM conversion WHERE id = :id", conversionId))
                .isNull();

        AttributionRow attribution = jdbc.sql("""
                SELECT click_id, partner_id, policy, referral_window_days, payout_type,
                       payout_value, commission_amount, commission_currency, reason_json
                FROM attribution WHERE conversion_id = :conversionId
                """)
                .param("conversionId", conversionId)
                .query((rs, rowNum) -> new AttributionRow(
                        rs.getString("click_id"),
                        rs.getLong("partner_id"),
                        rs.getString("policy"),
                        rs.getInt("referral_window_days"),
                        rs.getString("payout_type"),
                        rs.getBigDecimal("payout_value"),
                        rs.getBigDecimal("commission_amount"),
                        rs.getString("commission_currency"),
                        rs.getString("reason_json")))
                .single();
        assertThat(attribution.clickId()).isEqualTo(clickId);
        assertThat(attribution.partnerId()).isEqualTo(fixture.partnerId());
        assertThat(attribution.policy()).isEqualTo("LAST_CLICK");
        assertThat(attribution.windowDays()).isEqualTo(30);
        assertThat(attribution.payoutType()).isEqualTo("PERCENT");
        assertThat(attribution.payoutValue()).isEqualByComparingTo("8.0000");
        assertThat(attribution.commissionAmount()).isEqualByComparingTo("14.40");
        assertThat(attribution.currency()).isEqualTo("USD");

        JsonNode reason = json.readTree(attribution.reasonJson());
        assertThat(reason.get("policy").asText()).isEqualTo("LAST_CLICK");
        assertThat(reason.get("windowDays").asInt()).isEqualTo(30);
        assertThat(reason.get("candidateCount").asInt()).isEqualTo(1);
        assertThat(reason.get("winner").get("clickId").asText()).isEqualTo(clickId);
        assertThat(reason.get("winner").get("partnerId").asLong()).isEqualTo(fixture.partnerId());
        assertThat(reason.get("rejected").isArray()).isTrue();
        assertThat(reason.has("rejectionReason")).isFalse();

        assertThat(count("action_ledger")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT kind FROM action_ledger")
                .query(String.class).single()).isEqualTo("CREDIT");
        assertThat(jdbc.sql("SELECT amount FROM action_ledger")
                .query(BigDecimal.class).single()).isEqualByComparingTo("14.40");
        assertThat(scalar("SELECT status FROM outbox_event WHERE aggregate_id = :id", conversionId))
                .isEqualTo("DONE");
        assertThat(scalarLong("SELECT attempts FROM outbox_event WHERE aggregate_id = :id", conversionId))
                .isEqualTo(0);
        assertThat(scalar("SELECT last_error FROM outbox_event WHERE aggregate_id = :id", conversionId))
                .isNull();
    }

    @Test
    void reasonJsonExplainsAThreeClickJourney() {
        Fixture fixture = fixture(CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        String tooOld = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";
        String middle = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c4";
        String latest = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c5";
        insertClick(fixture, tooOld, VISITOR, WHEN.minus(Duration.ofDays(45)), false);
        insertClick(fixture, middle, VISITOR, WHEN.minus(Duration.ofDays(10)), false);
        insertClick(fixture, latest, VISITOR, WHEN.minus(Duration.ofDays(1)), false);
        long conversionId = insertConversion(fixture, fixture.saleEventId(), "ORD-JOURNEY",
                new BigDecimal("180.00"), latest, VISITOR, WHEN);
        insertOutbox(conversionId, ConversionAttributionHandler.EVENT_TYPE, WHEN);

        assertThat(worker.drain()).isEqualTo(1);

        JsonNode reason = json.readTree(scalar(
                "SELECT reason_json FROM attribution WHERE conversion_id = :id", conversionId));
        assertThat(reason.get("candidateCount").asInt()).isEqualTo(3);
        assertThat(reason.get("winner").get("clickId").asText()).isEqualTo(latest);
        assertThat(reason.get("rejected")).hasSize(2);
        assertThat(reason.get("rejected").get(0).get("clickId").asText()).isEqualTo(tooOld);
        assertThat(reason.get("rejected").get(0).get("reason").asText())
                .isEqualTo("OUTSIDE_REFERRAL_WINDOW");
        assertThat(reason.get("rejected").get(1).get("clickId").asText()).isEqualTo(middle);
        assertThat(reason.get("rejected").get(1).get("reason").asText())
                .isEqualTo("SUPERSEDED_BY_LATER_CLICK");
    }

    @Test
    void lastToCartPicksTheClickWithTheLatestAddToCartEvent() {
        Fixture fixture = fixture(CreditPolicy.LAST_TO_CART, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        String earlyClick = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.b1c2d3";
        String lateClick = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.b1c2d4";
        insertClick(fixture, earlyClick, VISITOR, WHEN.minus(Duration.ofDays(10)), false);
        insertClick(fixture, lateClick, VISITOR, WHEN.minus(Duration.ofDays(5)), false);
        insertConversion(fixture, fixture.cartEventId(), "CART-LATE", new BigDecimal("180.00"),
                lateClick, VISITOR, WHEN.minus(Duration.ofDays(4)));
        insertConversion(fixture, fixture.cartEventId(), "CART-EARLY", new BigDecimal("180.00"),
                earlyClick, VISITOR, WHEN.minus(Duration.ofDays(2)));
        long saleId = insertConversion(fixture, fixture.saleEventId(), "ORD-LTC",
                new BigDecimal("180.00"), lateClick, VISITOR, WHEN);
        insertOutbox(saleId, ConversionAttributionHandler.EVENT_TYPE, WHEN);

        assertThat(worker.drain()).isEqualTo(1);

        assertThat(scalar("SELECT click_id FROM attribution WHERE conversion_id = :id", saleId))
                .isEqualTo(earlyClick);
        JsonNode reason = json.readTree(scalar(
                "SELECT reason_json FROM attribution WHERE conversion_id = :id", saleId));
        assertThat(reason.get("rejected").get(0).get("reason").asText())
                .isEqualTo("SUPERSEDED_BY_LATER_CART");
    }

    @Test
    void rejectsAConversionWithNoEligibleClickAndWritesNoMoney() {
        Fixture fixture = fixture(CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        long conversionId = insertConversion(fixture, fixture.saleEventId(), "ORD-NONE",
                new BigDecimal("180.00"), null, null, WHEN);
        insertOutbox(conversionId, ConversionAttributionHandler.EVENT_TYPE, WHEN);

        assertThat(worker.drain()).isEqualTo(1);

        assertThat(scalar("SELECT status FROM conversion WHERE id = :id", conversionId))
                .isEqualTo("REJECTED");
        assertThat(scalar("SELECT rejection_reason FROM conversion WHERE id = :id", conversionId))
                .isEqualTo("NO_ELIGIBLE_CLICK");
        assertThat(count("attribution")).isZero();
        assertThat(count("action_ledger")).isZero();
        assertThat(scalar("SELECT status FROM outbox_event WHERE aggregate_id = :id", conversionId))
                .isEqualTo("DONE");
    }

    @Test
    void aRedeliveredNoteDoesNotAttributeOrPayTwice() {
        Fixture fixture = fixture(CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        String clickId = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";
        insertClick(fixture, clickId, VISITOR, WHEN.minusSeconds(86_400), false);
        long conversionId = insertConversion(fixture, fixture.saleEventId(), "ORD-TWICE",
                new BigDecimal("180.00"), clickId, null, WHEN);
        long outboxId = insertOutbox(conversionId, ConversionAttributionHandler.EVENT_TYPE, WHEN);

        assertThat(worker.drain()).isEqualTo(1);
        Long attributionId = jdbc.sql("SELECT id FROM attribution WHERE conversion_id = :id")
                .param("id", conversionId).query(Long.class).single();

        // Simulate a crash between the ledger write and marking the note DONE.
        jdbc.sql("""
                UPDATE outbox_event
                SET status = 'NEW', processed_at = NULL, next_attempt_at = :now
                WHERE id = :id
                """).param("now", utc(WHEN)).param("id", outboxId).update();

        assertThat(worker.drain()).isEqualTo(1);

        assertThat(count("attribution")).isEqualTo(1);
        assertThat(count("action_ledger")).isEqualTo(1);
        assertThat(scalar("SELECT status FROM conversion WHERE id = :id", conversionId))
                .isEqualTo("ATTRIBUTED");
        assertThat(jdbc.sql("SELECT id FROM attribution WHERE conversion_id = :id")
                .param("id", conversionId).query(Long.class).single()).isEqualTo(attributionId);
    }

    @Test
    void failedNotesRetryWithBackoffAndStopAfterFiveFailures() {
        long missingConversion = 900_000_000L + SEQUENCE.incrementAndGet();
        long outboxId = insertRawOutbox("CONVERSION_RECEIVED", missingConversion, WHEN);

        given(clock.instant()).willReturn(WHEN);
        assertThat(worker.drain()).isEqualTo(1);
        assertRetry(outboxId, 1, WHEN.plusSeconds(2), "Conversion " + missingConversion + " not found");

        assertThat(worker.drain()).isZero();

        Instant secondAttempt = WHEN.plusSeconds(2);
        given(clock.instant()).willReturn(secondAttempt);
        assertThat(worker.drain()).isEqualTo(1);
        assertRetry(outboxId, 2, secondAttempt.plusSeconds(8), "not found");

        Instant thirdAttempt = WHEN.plusSeconds(10);
        given(clock.instant()).willReturn(thirdAttempt);
        worker.drain();
        assertRetry(outboxId, 3, thirdAttempt.plusSeconds(30), "not found");

        Instant fourthAttempt = WHEN.plusSeconds(40);
        given(clock.instant()).willReturn(fourthAttempt);
        worker.drain();
        assertRetry(outboxId, 4, fourthAttempt.plusSeconds(120), "not found");

        Instant fifthAttempt = WHEN.plusSeconds(160);
        given(clock.instant()).willReturn(fifthAttempt);
        assertThat(worker.drain()).isEqualTo(1);
        assertThat(scalar("SELECT status FROM outbox_event WHERE id = :id", outboxId))
                .isEqualTo("FAILED");
        assertThat(scalarLong("SELECT attempts FROM outbox_event WHERE id = :id", outboxId))
                .isEqualTo(5);
        assertThat(scalar("SELECT last_error FROM outbox_event WHERE id = :id", outboxId))
                .asString().contains("not found");
        LocalDateTime processedAt = jdbc.sql(
                "SELECT processed_at FROM outbox_event WHERE id = :id")
                .param("id", outboxId).query(LocalDateTime.class).single();
        assertThat(processedAt).isEqualTo(utc(fifthAttempt));

        given(clock.instant()).willReturn(fifthAttempt.plusSeconds(3_600));
        assertThat(worker.drain()).isZero();
    }

    @Test
    void aFailedHandlerRollsBackItsWritesBeforeTheRetryIsRecorded() {
        Fixture fixture = fixture(CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        String clickId = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";
        insertClick(fixture, clickId, VISITOR, WHEN.minusSeconds(86_400), false);
        long conversionId = insertConversion(fixture, fixture.saleEventId(), "ORD-CONFLICT",
                new BigDecimal("180.00"), clickId, null, WHEN);
        long outboxId = insertOutbox(conversionId, ConversionAttributionHandler.EVENT_TYPE, WHEN);

        // Force a unique-key failure after the handler has flipped conversion status.
        jdbc.sql("""
                INSERT INTO attribution
                  (conversion_id, program_id, click_id, partner_id, policy,
                   referral_window_days, payout_type, payout_value,
                   commission_amount, commission_currency, decided_at, reason_json)
                VALUES
                  (:conversionId, :programId, :clickId, :partnerId, 'LAST_CLICK',
                   30, 'PERCENT', 8.0000, 14.40, 'USD', :decidedAt, '{}')
                """)
                .param("conversionId", conversionId)
                .param("programId", fixture.programId())
                .param("clickId", clickId)
                .param("partnerId", fixture.partnerId())
                .param("decidedAt", utc(WHEN))
                .update();

        assertThat(worker.drain()).isEqualTo(1);

        assertThat(scalar("SELECT status FROM conversion WHERE id = :id", conversionId))
                .isEqualTo("PENDING");
        assertThat(scalar("SELECT status FROM outbox_event WHERE id = :id", outboxId))
                .isEqualTo("NEW");
        assertThat(scalarLong("SELECT attempts FROM outbox_event WHERE id = :id", outboxId))
                .isEqualTo(1);
        assertThat(count("action_ledger")).isZero();
    }

    @Test
    void reversalWritesAnOppositeLedgerRowAndIsIdempotent() {
        Fixture fixture = fixture(CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        String clickId = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";
        insertClick(fixture, clickId, VISITOR, WHEN.minusSeconds(86_400), false);
        long conversionId = insertConversion(fixture, fixture.saleEventId(), "ORD-REFUND",
                new BigDecimal("180.00"), clickId, null, WHEN);
        insertOutbox(conversionId, ConversionAttributionHandler.EVENT_TYPE, WHEN);
        worker.drain();

        assertThat(reversals.reverse(conversionId)).isTrue();

        assertThat(scalar("SELECT status FROM conversion WHERE id = :id", conversionId))
                .isEqualTo("REVERSED");
        assertThat(count("action_ledger")).isEqualTo(2);
        assertThat(jdbc.sql("SELECT kind FROM action_ledger ORDER BY id")
                .query(String.class).list()).containsExactly("CREDIT", "REVERSAL");
        List<BigDecimal> amounts = jdbc.sql("SELECT amount FROM action_ledger ORDER BY id")
                .query(BigDecimal.class).list();
        assertThat(amounts).hasSize(2);
        assertThat(amounts.get(0)).isEqualByComparingTo("14.40");
        assertThat(amounts.get(1)).isEqualByComparingTo("-14.40");
        assertThat(jdbc.sql("""
                SELECT SUM(amount) FROM action_ledger
                WHERE conversion_id = :conversionId
                """).param("conversionId", conversionId).query(BigDecimal.class).single())
                .isEqualByComparingTo("0");

        assertThat(reversals.reverse(conversionId)).isFalse();
        assertThat(count("action_ledger")).isEqualTo(2);
    }

    @Test
    void reversingAPendingSaleStopsTheWorkerFromAttributingIt() {
        Fixture fixture = fixture(CreditPolicy.LAST_CLICK, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        String clickId = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";
        insertClick(fixture, clickId, VISITOR, WHEN.minusSeconds(86_400), false);
        long conversionId = insertConversion(fixture, fixture.saleEventId(), "ORD-EARLY-REFUND",
                new BigDecimal("180.00"), clickId, null, WHEN);
        insertOutbox(conversionId, ConversionAttributionHandler.EVENT_TYPE, WHEN);

        assertThat(reversals.reverse(conversionId)).isTrue();
        assertThat(worker.drain()).isEqualTo(1);

        assertThat(scalar("SELECT status FROM conversion WHERE id = :id", conversionId))
                .isEqualTo("REVERSED");
        assertThat(count("attribution")).isZero();
        assertThat(count("action_ledger")).isZero();
        assertThat(scalar("SELECT status FROM outbox_event WHERE aggregate_id = :id", conversionId))
                .isEqualTo("DONE");
    }

    @Test
    void attributesByVisitorKeyWhenTheClickIdWasLost() {
        Fixture fixture = fixture(CreditPolicy.FIRST_CLICK, 30, PayoutType.PERCENT,
                new BigDecimal("8.0000"));
        String clickId = "01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3";
        insertClick(fixture, clickId, VISITOR, WHEN.minusSeconds(86_400), false);
        long conversionId = insertConversion(fixture, fixture.saleEventId(), "ORD-NO-CLICK",
                new BigDecimal("180.00"), null, VISITOR, WHEN);
        insertOutbox(conversionId, ConversionAttributionHandler.EVENT_TYPE, WHEN);

        assertThat(worker.drain()).isEqualTo(1);

        assertThat(scalar("SELECT status FROM conversion WHERE id = :id", conversionId))
                .isEqualTo("ATTRIBUTED");
        assertThat(scalar("SELECT click_id FROM attribution WHERE conversion_id = :id", conversionId))
                .isEqualTo(clickId);
        assertThat(scalar("SELECT policy FROM attribution WHERE conversion_id = :id", conversionId))
                .isEqualTo("FIRST_CLICK");
    }

    private void assertRetry(long outboxId, int expectedAttempts, Instant expectedNext,
                             String errorPart) {
        assertThat(scalar("SELECT status FROM outbox_event WHERE id = :id", outboxId))
                .isEqualTo("NEW");
        assertThat(scalarLong("SELECT attempts FROM outbox_event WHERE id = :id", outboxId))
                .isEqualTo(expectedAttempts);
        assertThat(jdbc.sql("SELECT next_attempt_at FROM outbox_event WHERE id = :id")
                .param("id", outboxId).query(LocalDateTime.class).single())
                .isEqualTo(utc(expectedNext));
        assertThat(scalar("SELECT last_error FROM outbox_event WHERE id = :id", outboxId))
                .asString().contains(errorPart);
    }

    private Fixture fixture(CreditPolicy policy, int windowDays, PayoutType payoutType,
                            BigDecimal payoutValue) {
        long programId = insertProgram(policy, windowDays);
        long partnerId = insertPartner(programId);
        long saleEventId = insertEventType(programId, "Online Sale", "SALE", payoutType, payoutValue);
        long cartEventId = insertEventType(programId, "Add to Cart", "CART",
                PayoutType.FLAT, BigDecimal.ZERO);
        long linkId = insertLink(programId, partnerId, saleEventId);
        return new Fixture(programId, partnerId, saleEventId, cartEventId, linkId);
    }

    private long insertProgram(CreditPolicy policy, int windowDays) {
        String slug = "test-" + SEQUENCE.incrementAndGet();
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO program
                  (name, slug, tracking_domain, site_domain, referral_window_days,
                   default_credit_policy, currency_code)
                VALUES
                  (:name, :slug, 'go.test.example', 'shop.test.example', :windowDays,
                   :policy, 'USD')
                """)
                .param("name", "Test Program " + slug)
                .param("slug", slug)
                .param("windowDays", windowDays)
                .param("policy", policy.name())
                .update(key);
        long id = key.getKey().longValue();
        programIds.add(id);
        return id;
    }

    private long insertPartner(long programId) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO partner (program_id, name, slug, status)
                VALUES (:programId, 'Test Partner', :slug, 'ACTIVE')
                """)
                .param("programId", programId)
                .param("slug", "partner-" + SEQUENCE.incrementAndGet())
                .update(key);
        return key.getKey().longValue();
    }

    private long insertEventType(long programId, String name, String kind,
                                 PayoutType payoutType, BigDecimal payoutValue) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO event_type
                  (program_id, name, kind, payout_type, default_payout, payout_currency)
                VALUES
                  (:programId, :name, :kind, :payoutType, :payoutValue, 'USD')
                """)
                .param("programId", programId)
                .param("name", name)
                .param("kind", kind)
                .param("payoutType", payoutType.name())
                .param("payoutValue", payoutValue)
                .update(key);
        return key.getKey().longValue();
    }

    private long insertLink(long programId, long partnerId, long eventTypeId) {
        String token = String.format("t%011d", (SEQUENCE.incrementAndGet() % 99_999_999_999L));
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO tracking_link
                  (program_id, partner_id, event_type_id, token, destination_url,
                   campaign, priority, active)
                VALUES
                  (:programId, :partnerId, :eventTypeId, :token, 'https://shop.test.example/',
                   'test', 0, 1)
                """)
                .param("programId", programId)
                .param("partnerId", partnerId)
                .param("eventTypeId", eventTypeId)
                .param("token", token)
                .update(key);
        return key.getKey().longValue();
    }

    private void insertClick(Fixture fixture, String clickId, String visitorKey,
                             Instant occurredAt, boolean bot) {
        jdbc.sql("""
                INSERT INTO click
                  (click_id, program_id, partner_id, tracking_link_id, visitor_key,
                   destination_url, dedupe_bucket, occurred_at, is_bot)
                VALUES
                  (:clickId, :programId, :partnerId, :linkId, :visitorKey,
                   'https://shop.test.example/', :bucket, :occurredAt, :bot)
                """)
                .param("clickId", clickId)
                .param("programId", fixture.programId())
                .param("partnerId", fixture.partnerId())
                .param("linkId", fixture.linkId())
                .param("visitorKey", visitorKey)
                .param("bucket", SEQUENCE.incrementAndGet())
                .param("occurredAt", utc(occurredAt))
                .param("bot", bot)
                .update();
    }

    private long insertConversion(Fixture fixture, long eventTypeId, String orderRef,
                                  BigDecimal amount, String clickId, String visitorKey,
                                  Instant occurredAt) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO conversion
                  (program_id, event_type_id, order_ref, amount, currency,
                   click_id, visitor_key, source, occurred_at)
                VALUES
                  (:programId, :eventTypeId, :orderRef, :amount, 'USD',
                   :clickId, :visitorKey, 'TAG', :occurredAt)
                """)
                .param("programId", fixture.programId())
                .param("eventTypeId", eventTypeId)
                .param("orderRef", orderRef)
                .param("amount", amount)
                .param("clickId", clickId)
                .param("visitorKey", visitorKey)
                .param("occurredAt", utc(occurredAt))
                .update(key);
        return key.getKey().longValue();
    }

    private long insertOutbox(long conversionId, String eventType, Instant nextAttemptAt) {
        return insertRawOutbox(eventType, conversionId, nextAttemptAt);
    }

    private long insertRawOutbox(String eventType, long aggregateId, Instant nextAttemptAt) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO outbox_event (event_type, aggregate_id, status, next_attempt_at)
                VALUES (:eventType, :aggregateId, 'NEW', :nextAttemptAt)
                """)
                .param("eventType", eventType)
                .param("aggregateId", aggregateId)
                .param("nextAttemptAt", utc(nextAttemptAt))
                .update(key);
        long id = key.getKey().longValue();
        outboxIds.add(id);
        return id;
    }

    private String scalar(String sql, long id) {
        return jdbc.sql(sql).param("id", id).query(String.class).optional().orElse(null);
    }

    private Long scalarLong(String sql, long id) {
        return jdbc.sql(sql).param("id", id).query(Long.class).optional().orElse(null);
    }

    private long count(String table) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table).query(Long.class).single();
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private record Fixture(long programId, long partnerId, long saleEventId,
                           long cartEventId, long linkId) {
    }

    private record AttributionRow(String clickId, long partnerId, String policy,
                                  int windowDays, String payoutType, BigDecimal payoutValue,
                                  BigDecimal commissionAmount, String currency,
                                  String reasonJson) {
    }
}
