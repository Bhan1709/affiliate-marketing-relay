package com.relay.reporting;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.relay.reporting.ConversionQueryService.ConversionDetailView;
import com.relay.reporting.ConversionQueryService.ConversionsPageView;

@RestController
@RequestMapping("/api/v1/conversions")
public class ConversionQueryController {

    private final ConversionQueryService conversions;

    public ConversionQueryController(ConversionQueryService conversions) {
        this.conversions = conversions;
    }

    @GetMapping
    public ConversionsPageView list(
            @RequestParam String program,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long eventTypeId,
            @RequestParam(required = false) Long partnerId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return conversions.list(
                program, status, eventTypeId, partnerId, from, to, q, page, pageSize);
    }

    @GetMapping("/{id}")
    public ConversionDetailView detail(@PathVariable long id) {
        return conversions.detail(id);
    }
}
