package com.relay.reporting;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;
import com.relay.reporting.ConversionQueryRepository.AttributionRow;
import com.relay.reporting.ConversionQueryRepository.ConversionRow;
import com.relay.reporting.ConversionQueryRepository.DetailRow;
import com.relay.reporting.ConversionQueryRepository.Filter;
import com.relay.shared.InvalidRequestException;
import com.relay.shared.NotFoundException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The console's conversion list and the detail view behind the Why panel. */
@Service
public class ConversionQueryService {

    private static final Set<String> STATUSES =
            Set.of("PENDING", "ATTRIBUTED", "REJECTED", "REVERSED");
    private static final int MAX_PAGE_SIZE = 100;

    private final ConversionQueryRepository repository;
    private final ObjectMapper json;

    public ConversionQueryService(ConversionQueryRepository repository, ObjectMapper json) {
        this.repository = repository;
        this.json = json;
    }

    public ConversionsPageView list(String programSlug, String status, Long eventTypeId,
                                    Long partnerId, LocalDate from, LocalDate to, String q,
                                    int page, int pageSize) {
        if (programSlug == null || programSlug.isBlank()) {
            throw new InvalidRequestException("program is required");
        }
        if (page < 1) {
            throw new InvalidRequestException("page must be 1 or more");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("pageSize must be between 1 and " + MAX_PAGE_SIZE);
        }
        String normalizedStatus = null;
        if (status != null && !status.isBlank()) {
            normalizedStatus = status.trim().toUpperCase(java.util.Locale.ROOT);
            if (!STATUSES.contains(normalizedStatus)) {
                throw new InvalidRequestException("Unknown conversion status '" + status + "'");
            }
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidRequestException("from must be on or before to");
        }
        String orderQuery = q == null || q.isBlank() ? null : q.trim();
        ConversionQueryRepository.ProgramRef program = repository
                .findProgramBySlug(programSlug.trim())
                .orElseThrow(() -> new NotFoundException("Unknown program '" + programSlug + "'"));

        Filter filter = new Filter(
                program.id(), normalizedStatus, eventTypeId, partnerId,
                from, to, orderQuery, page, pageSize);
        long total = repository.count(filter);
        List<ConversionRowView> items = repository.list(filter).stream()
                .map(ConversionRowView::from)
                .toList();
        long totalPages = total == 0 ? 0 : (total + pageSize - 1) / pageSize;
        return new ConversionsPageView(items, page, pageSize, total, totalPages);
    }

    public ConversionDetailView detail(long id) {
        DetailRow conversion = repository.findDetail(id)
                .orElseThrow(() -> new NotFoundException("Conversion " + id + " not found"));
        List<ItemView> items = repository.findItems(id).stream()
                .map(item -> new ItemView(item.sku(), item.quantity(), item.price()))
                .toList();
        AttributionView attribution = repository.findAttribution(id)
                .map(this::toAttribution)
                .orElse(null);
        List<LedgerEntryView> ledger = repository.findLedger(id).stream()
                .map(entry -> new LedgerEntryView(
                        entry.id(), entry.kind(), entry.amount(), entry.currency(),
                        entry.occurredAt(), entry.createdAt()))
                .toList();
        List<OutboxEventView> outbox = repository.findOutbox(id).stream()
                .map(event -> new OutboxEventView(
                        event.id(), event.eventType(), event.status(), event.attempts(),
                        event.nextAttemptAt(), event.processedAt(), event.createdAt(),
                        event.lastError()))
                .toList();
        return new ConversionDetailView(
                conversion.id(), conversion.programId(), conversion.programSlug(),
                conversion.programName(), conversion.eventTypeId(), conversion.eventTypeName(),
                conversion.eventTypeKind(), conversion.orderRef(), conversion.amount(),
                conversion.currency(), conversion.status(), conversion.rejectionReason(),
                conversion.source(), conversion.clickId(), conversion.occurredAt(),
                conversion.receivedAt(), attribution, items, ledger, outbox);
    }

    private AttributionView toAttribution(AttributionRow row) {
        JsonNode reason;
        try {
            reason = json.readTree(row.reasonJson());
        } catch (Exception failure) {
            throw new IllegalStateException(
                    "Attribution " + row.id() + " has unreadable reason_json", failure);
        }
        return new AttributionView(
                row.id(), row.clickId(), row.partnerId(), row.partnerName(), row.policy(),
                row.referralWindowDays(), row.payoutType(), row.payoutValue(),
                row.commissionAmount(), row.commissionCurrency(), row.decidedAt(), reason);
    }

    public record ConversionsPageView(
            List<ConversionRowView> items, int page, int pageSize, long total, long totalPages) {
    }

    public record ConversionRowView(
            long id, String orderRef, long eventTypeId, String eventTypeName,
            String eventTypeKind, BigDecimal amount, String currency, String status,
            String rejectionReason, String source, String clickId, Instant occurredAt,
            Instant receivedAt, Long partnerId, String partnerName,
            BigDecimal commissionAmount, String commissionCurrency) {
        static ConversionRowView from(ConversionRow row) {
            return new ConversionRowView(
                    row.id(), row.orderRef(), row.eventTypeId(), row.eventTypeName(),
                    row.eventTypeKind(), row.amount(), row.currency(), row.status(),
                    row.rejectionReason(), row.source(), row.clickId(), row.occurredAt(),
                    row.receivedAt(), row.partnerId(), row.partnerName(),
                    row.commissionAmount(), row.commissionCurrency());
        }
    }

    public record ConversionDetailView(
            long id, long programId, String program, String programName,
            long eventTypeId, String eventTypeName, String eventTypeKind,
            String orderRef, BigDecimal amount, String currency, String status,
            String rejectionReason, String source, String clickId, Instant occurredAt,
            Instant receivedAt, AttributionView attribution, List<ItemView> items,
            List<LedgerEntryView> ledger, List<OutboxEventView> outbox) {
    }

    public record AttributionView(
            long id, String clickId, long partnerId, String partnerName,
            CreditPolicy policy, int referralWindowDays, PayoutType payoutType,
            BigDecimal payoutValue, BigDecimal commissionAmount, String commissionCurrency,
            Instant decidedAt, JsonNode reason) {
    }

    public record ItemView(String sku, int quantity, BigDecimal price) {
    }

    public record LedgerEntryView(long id, String kind, BigDecimal amount, String currency,
                                  Instant occurredAt, Instant createdAt) {
    }

    public record OutboxEventView(long id, String eventType, String status, int attempts,
                                  Instant nextAttemptAt, Instant processedAt,
                                  Instant createdAt, String lastError) {
    }
}
