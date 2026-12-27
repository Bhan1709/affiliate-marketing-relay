package com.relay.attribution;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;

/** Turns a CONVERSION_RECEIVED note into an attribution decision and ledger entry. */
@Component
public class ConversionAttributionHandler implements OutboxEventHandler {

    public static final String EVENT_TYPE = "CONVERSION_RECEIVED";

    private final AttributionRepository repository;
    private final AttributionEngine engine = new AttributionEngine();
    private final ObjectMapper json;
    private final Clock clock;

    public ConversionAttributionHandler(AttributionRepository repository,
                                        ObjectMapper json, Clock clock) {
        this.repository = repository;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }

    @Override
    public void handle(long conversionId) {
        AttributionRepository.ConversionContext conversion = repository
                .lockConversionForAttribution(conversionId)
                .orElseThrow(() -> new IllegalStateException(
                        "Conversion " + conversionId + " not found"));
        if (!"PENDING".equals(conversion.status())) {
            // Already decided, or reversed before the worker got here. Safe to skip.
            return;
        }

        String visitorKey = conversion.visitorKey();
        if (visitorKey == null && conversion.clickId() != null) {
            visitorKey = repository.findClickVisitorKey(
                    conversion.programId(), conversion.clickId()).orElse(null);
        }

        List<ClickCandidate> clicks = repository.findCandidates(
                conversion.programId(), conversion.clickId(), visitorKey);
        List<CartTouch> carts = repository.findCartTouches(
                conversion.programId(), conversion.clickId(), visitorKey, conversion.saleAt());

        AttributionInput input = new AttributionInput(
                conversion.programId(),
                conversion.clickId(),
                visitorKey,
                conversion.saleAt(),
                conversion.amount(),
                conversion.policy(),
                conversion.windowDays(),
                conversion.payoutType(),
                conversion.payoutValue(),
                clicks,
                carts);
        AttributionDecision decision = engine.decide(input);

        if (!decision.attributed()) {
            repository.markRejected(conversion.id(), decision.rejectionReason());
            return;
        }

        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        String reasonJson;
        try {
            reasonJson = json.writeValueAsString(decision.reason());
        } catch (Exception failure) {
            throw new IllegalStateException("Could not serialize attribution reason", failure);
        }

        if (repository.markAttributed(conversion.id()) == 0) {
            return;
        }
        long attributionId = repository.insertAttribution(
                conversion, decision, nowUtc, reasonJson);
        repository.insertCredit(
                conversion,
                decision.winner().partnerId(),
                attributionId,
                decision.commissionAmount(),
                nowUtc);
    }
}
