package com.relay.tag;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.relay.catalog.CatalogLookup;
import com.relay.click.VisitorKey;
import com.relay.reporting.LiveEvent;
import com.relay.reporting.LiveEvents;
import com.relay.shared.InvalidRequestException;

@Service
public class ConversionIngestion {
    
    private final CatalogLookup catalog;
    private final ConversionRepository conversions;
    private final VisitorKey visitorKeys;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final LiveEvents liveEvents;

    public ConversionIngestion(CatalogLookup catalog, ConversionRepository conversions,
                               VisitorKey visitorKeys, TransactionTemplate transactions,
                               Clock clock, LiveEvents liveEvents) {
        this.catalog = catalog;
        this.conversions = conversions;
        this.visitorKeys = visitorKeys;
        this.transactions = transactions;
        this.clock = clock;
        this.liveEvents = liveEvents;
    }

    public RecordedConversion record(ConversionRequest request) {
        long programId = catalog.findProgramIdBySlug(request.program())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown program '" + request.program() + "'"));
        long eventTypeId = catalog.findEventTypeId(programId, request.eventType())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown event type '" + request.eventType() + "' for this program"));
        requireKnownCurrency(request.currency());

        Instant occurredAt = request.occurredAt() != null ? request.occurredAt() : clock.instant();
        LocalDateTime occurredAtUtc = LocalDateTime.ofInstant(occurredAt, ZoneOffset.UTC);
        List<ConversionRequest.Item> items = request.items() == null ? List.of() : request.items();
        String visitorKey = request.visitorId() == null || request.visitorId().isBlank()
                ? null
                : visitorKeys.from(request.visitorId(), null, null);
        // The browser tag is the default reporter; a shop's backend can declare
        // itself as the source of a server-to-server report.
        String source = "SERVER".equals(request.source()) ? "SERVER" : "TAG";

        try {
            Long id = transactions.execute(status -> {
                long conversionId = conversions.insertConversion(
                        programId, eventTypeId, request.orderRef(), request.amount(),
                        request.currency(), request.clickId(), visitorKey, source, occurredAtUtc);
                for (ConversionRequest.Item item : items) {
                    conversions.insertItem(conversionId, item);
                }
                conversions.insertOutboxNote(conversionId);
                return conversionId;
            });
            if (id == null) {
                throw new IllegalStateException("transaction returned no conversion id");
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("conversionId", id);
            data.put("orderRef", request.orderRef());
            data.put("eventType", request.eventType());
            data.put("amount", request.amount());
            data.put("currency", request.currency());
            liveEvents.publishAfterCommit(new LiveEvent(
                    "CONVERSION_RECEIVED", Instant.now(clock), programId, data));
            return new RecordedConversion(id, request.orderRef(), "PENDING", true);
        } catch (DuplicateKeyException duplicate) {
            // The first report of this order has committed. Answer with it, as a retry.
            ConversionRepository.ExistingConversion existing = conversions
                    .findByOrderKey(programId, eventTypeId, request.orderRef())
                    .orElseThrow(() -> new IllegalStateException(
                            "duplicate order key but no existing conversion for " + request.orderRef(),
                            duplicate));
            return new RecordedConversion(
                    existing.id(), existing.orderRef(), existing.status(), false);
        }
    }

    private static void requireKnownCurrency(String code) {
        try {
            Currency.getInstance(code);
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("Unknown currency '" + code + "'");
        }
    }
}
