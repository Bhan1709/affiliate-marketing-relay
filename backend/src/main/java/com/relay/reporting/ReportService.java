package com.relay.reporting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.relay.reporting.ReportRepository.ClickDay;
import com.relay.reporting.ReportRepository.FailedOutboxRow;
import com.relay.reporting.ReportRepository.PartnerSummaryRow;
import com.relay.reporting.ReportRepository.ProgramRef;
import com.relay.reporting.ReportRepository.SalesDay;
import com.relay.shared.InvalidRequestException;
import com.relay.shared.NotFoundException;

/** Reads the dashboard and leaderboard reports. All dates are UTC days. */
@Service
public class ReportService {

    public static final int MAX_EFFICACY_DAYS = 90;
    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");

    private final ReportRepository repository;
    private final Clock clock;

    public ReportService(ReportRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public EfficacyReportView efficacy(String programSlug, int days) {
        if (days < 1 || days > MAX_EFFICACY_DAYS) {
            throw new InvalidRequestException(
                    "days must be between 1 and " + MAX_EFFICACY_DAYS);
        }
        ProgramRef program = requireProgram(programSlug);
        LocalDate today = clock.instant().atZone(ZoneOffset.UTC).toLocalDate();
        LocalDate from = today.minusDays(days - 1L);
        LocalDate toExclusive = today.plusDays(1);

        Map<LocalDate, ClickDay> clicks = new HashMap<>();
        for (ClickDay click : repository.clicksByDay(program.id(), from, toExclusive)) {
            clicks.put(click.day(), click);
        }
        Map<LocalDate, SalesDay> sales = new HashMap<>();
        for (SalesDay sale : repository.salesByDay(program.id(), from, toExclusive)) {
            sales.put(sale.day(), sale);
        }

        List<EfficacyDayView> dayViews = new ArrayList<>(days);
        long totalInitiated = 0;
        long totalAttributable = 0;
        long totalConversions = 0;
        long totalAttributed = 0;
        BigDecimal totalAttributedSales = ZERO_MONEY;
        for (LocalDate date = from; !date.isAfter(today); date = date.plusDays(1)) {
            ClickDay click = clicks.get(date);
            SalesDay sale = sales.get(date);
            long initiated = click == null ? 0 : click.initiated();
            long attributable = click == null ? 0 : click.attributable();
            long conversions = sale == null ? 0 : sale.conversions();
            long attributed = sale == null ? 0 : sale.attributedConversions();
            BigDecimal attributedSales = sale == null || sale.attributedSalesAmount() == null
                    ? ZERO_MONEY
                    : sale.attributedSalesAmount();
            dayViews.add(new EfficacyDayView(
                    date, initiated, attributable, ratio(attributable, initiated),
                    conversions, attributed, attributedSales));
            totalInitiated += initiated;
            totalAttributable += attributable;
            totalConversions += conversions;
            totalAttributed += attributed;
            totalAttributedSales = totalAttributedSales.add(attributedSales);
        }
        return new EfficacyReportView(
                program.slug(), program.currencyCode(), from, today, dayViews,
                new EfficacyTotalsView(
                        totalInitiated, totalAttributable, ratio(totalAttributable, totalInitiated),
                        totalConversions, totalAttributed, totalAttributedSales));
    }

    public PartnerLeaderboardView partners(String programSlug) {
        ProgramRef program = requireProgram(programSlug);
        List<PartnerSummaryRow> rows = repository.partnerLeaderboard(program.id());
        List<PartnerSummaryView> views = rows.stream()
                .map(row -> new PartnerSummaryView(
                        row.id(), row.name(), row.slug(), row.status(), row.clicks(),
                        row.attributedConversions(), row.attributedSalesAmount(),
                        row.credited(), row.reversed(), row.netOwed()))
                .toList();
        BigDecimal totalNetOwed = ZERO_MONEY;
        for (PartnerSummaryRow row : rows) {
            totalNetOwed = totalNetOwed.add(row.netOwed());
        }
        return new PartnerLeaderboardView(
                program.slug(), program.currencyCode(), views, totalNetOwed);
    }

    public List<FailedOutboxView> failedOutbox(String programSlug) {
        Long programId = null;
        if (programSlug != null && !programSlug.isBlank()) {
            programId = requireProgram(programSlug).id();
        }
        return repository.failedOutbox(programId).stream()
                .map(FailedOutboxView::from)
                .toList();
    }

    private ProgramRef requireProgram(String slug) {
        if (slug == null || slug.isBlank()) {
            throw new InvalidRequestException("program is required");
        }
        return repository.findProgramBySlug(slug.trim())
                .orElseThrow(() -> new NotFoundException("Unknown program '" + slug + "'"));
    }

    private static BigDecimal ratio(long part, long whole) {
        if (whole <= 0) {
            return null;
        }
        return BigDecimal.valueOf(part)
                .divide(BigDecimal.valueOf(whole), 4, RoundingMode.HALF_UP);
    }

    public record EfficacyReportView(
            String program, String currency, LocalDate from, LocalDate to,
            List<EfficacyDayView> days, EfficacyTotalsView totals) {
    }

    public record EfficacyDayView(
            LocalDate date, long initiated, long attributable, BigDecimal efficacy,
            long conversions, long attributedConversions, BigDecimal attributedSalesAmount) {
    }

    public record EfficacyTotalsView(
            long initiated, long attributable, BigDecimal efficacy,
            long conversions, long attributedConversions, BigDecimal attributedSalesAmount) {
    }

    public record PartnerSummaryView(
            long id, String name, String slug, String status, long clicks,
            long attributedConversions, BigDecimal attributedSalesAmount,
            BigDecimal credited, BigDecimal reversed, BigDecimal netOwed) {
    }

    public record PartnerLeaderboardView(
            String program, String currency, List<PartnerSummaryView> partners,
            BigDecimal totalNetOwed) {
    }

    public record FailedOutboxView(
            long id, String eventType, long aggregateId, String status, int attempts,
            Instant nextAttemptAt, Instant createdAt, Instant processedAt, String lastError,
            Long programId, String orderRef) {
        static FailedOutboxView from(FailedOutboxRow row) {
            return new FailedOutboxView(
                    row.id(), row.eventType(), row.aggregateId(), row.status(), row.attempts(),
                    row.nextAttemptAt(), row.createdAt(), row.processedAt(), row.lastError(),
                    row.programId(), row.orderRef());
        }
    }
}
