package com.relay.attribution;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;
import com.relay.click.VisitorKey;
import com.relay.shared.InvalidRequestException;

/** Runs the real attribution engine on a made-up journey without writing anything. */
@Service
public class AttributionSimulator {

    private final SimulationRepository repository;
    private final VisitorKey visitorKeys;
    private final AttributionEngine engine = new AttributionEngine();

    public AttributionSimulator(SimulationRepository repository, VisitorKey visitorKeys) {
        this.repository = repository;
        this.visitorKeys = visitorKeys;
    }

    public SimulationResponse simulate(SimulationRequest request) {
        SimulationRepository.ProgramInfo program = repository
                .findProgramBySlug(request.program().trim())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown program '" + request.program() + "'"));
        SimulationRepository.EventTypeInfo eventType = repository
                .findEventType(program.id(), request.eventType().trim())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown event type '" + request.eventType() + "' for this program"));

        Map<Long, SimulationRepository.PartnerInfo> partners = new LinkedHashMap<>();
        for (SimulationRepository.PartnerInfo partner : repository.findPartners(program.id())) {
            partners.put(partner.id(), partner);
        }

        CreditPolicy policy = request.policy() == null ? program.defaultPolicy() : request.policy();
        int windowDays = request.windowDays() == null
                ? program.referralWindowDays()
                : request.windowDays();
        PayoutType payoutType = request.payoutType() == null
                ? eventType.payoutType()
                : request.payoutType();
        BigDecimal payoutValue = request.payoutValue() == null
                ? eventType.defaultPayout()
                : request.payoutValue();
        validatePayout(payoutType, payoutValue);

        String journeyVisitorKey = key(request.visitorId());
        String conversionVisitorKey = journeyVisitorKey;
        String conversionClickId = blankToNull(request.clickId());

        List<ClickCandidate> clicks = (request.clicks() == null ? List.<SimulationRequest.ClickInput>of()
                : request.clicks()).stream()
                .map(click -> {
                    SimulationRepository.PartnerInfo partner = partners.get(click.partnerId());
                    if (partner == null) {
                        throw new InvalidRequestException(
                                "Unknown partner " + click.partnerId() + " for this program");
                    }
                    String clickVisitorKey = click.visitorId() != null && !click.visitorId().isBlank()
                            ? key(click.visitorId())
                            : journeyVisitorKey;
                    boolean partnerActive = click.partnerActive() != null
                            ? click.partnerActive()
                            : partner.active();
                    return new ClickCandidate(
                            click.clickId().trim(),
                            program.id(),
                            partner.id(),
                            partnerActive,
                            0L,
                            click.priority() == null ? 0 : click.priority(),
                            clickVisitorKey,
                            click.clickedAt(),
                            Boolean.TRUE.equals(click.bot()));
                })
                .toList();

        List<CartTouch> carts = (request.cartTouches() == null
                ? List.<SimulationRequest.CartInput>of()
                : request.cartTouches()).stream()
                .map(cart -> new CartTouch(cart.clickId().trim(), cart.occurredAt()))
                .toList();

        AttributionInput input = new AttributionInput(
                program.id(),
                conversionClickId,
                conversionVisitorKey,
                request.occurredAt(),
                request.amount(),
                policy,
                windowDays,
                payoutType,
                payoutValue,
                clicks,
                carts);
        AttributionDecision decision = engine.decide(input);
        AttributionReason.Winner winner = decision.attributed()
                ? new AttributionReason.Winner(
                        decision.winner().clickId(), decision.winner().partnerId())
                : null;
        Map<Long, String> partnerNames = new LinkedHashMap<>();
        partners.forEach((id, partner) -> partnerNames.put(id, partner.name()));
        return new SimulationResponse(
                decision.attributed(),
                decision.rejectionReason(),
                decision.policy(),
                decision.windowDays(),
                winner,
                decision.payoutType(),
                decision.payoutValue(),
                decision.commissionAmount(),
                decision.reason(),
                partnerNames);
    }

    private String key(String visitorId) {
        return visitorId == null || visitorId.isBlank()
                ? null
                : visitorKeys.from(visitorId.trim(), null, null);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static void validatePayout(PayoutType type, BigDecimal value) {
        if (value == null || value.signum() < 0) {
            throw new InvalidRequestException("Payout must be zero or more");
        }
        if (type == PayoutType.PERCENT && value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new InvalidRequestException("A percentage payout must be between 0 and 100");
        }
    }

    public record SimulationResponse(
            boolean attributed, String rejectionReason, CreditPolicy policy, int windowDays,
            AttributionReason.Winner winner, PayoutType payoutType, BigDecimal payoutValue,
            BigDecimal commissionAmount, AttributionReason reason,
            Map<Long, String> partnerNames) {
    }
}
