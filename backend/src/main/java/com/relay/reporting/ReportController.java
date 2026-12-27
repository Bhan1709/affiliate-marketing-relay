package com.relay.reporting;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.relay.reporting.ReportService.EfficacyReportView;
import com.relay.reporting.ReportService.FailedOutboxView;
import com.relay.reporting.ReportService.PartnerLeaderboardView;

@RestController
@RequestMapping("/api/v1")
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/reports/efficacy")
    public EfficacyReportView efficacy(@RequestParam String program,
                                       @RequestParam(defaultValue = "14") int days) {
        return reports.efficacy(program, days);
    }

    @GetMapping("/reports/partners")
    public PartnerLeaderboardView partners(@RequestParam String program) {
        return reports.partners(program);
    }

    @GetMapping("/outbox/failed")
    public List<FailedOutboxView> failedOutbox(
            @RequestParam(required = false) String program) {
        return reports.failedOutbox(program);
    }
}
