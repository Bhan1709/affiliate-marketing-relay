package com.relay.tag;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.relay.catalog.CatalogLookup;
import com.relay.click.VisitorKey;
import com.relay.reporting.LiveEvent;
import com.relay.reporting.LiveEvents;
import com.relay.shared.InvalidRequestException;

@Service
public class PageloadIngestion {

    private final CatalogLookup catalog;
    private final PageloadRepository pageloads;
    private final VisitorKey visitorKeys;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final LiveEvents liveEvents;

    public PageloadIngestion(CatalogLookup catalog, PageloadRepository pageloads,
                             VisitorKey visitorKeys, TransactionTemplate transactions,
                             Clock clock, LiveEvents liveEvents) {
        this.catalog = catalog;
        this.pageloads = pageloads;
        this.visitorKeys = visitorKeys;
        this.transactions = transactions;
        this.clock = clock;
        this.liveEvents = liveEvents;
    }

    public void record(PageloadRequest request, String ipAddress, String userAgent) {
        long programId = catalog.findProgramIdBySlug(request.program())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown program '" + request.program() + "'"));
        String visitorKey = visitorKeys.from(request.visitorId(), ipAddress, userAgent);
        Instant now = clock.instant();
        LocalDateTime occurredAt = LocalDateTime.ofInstant(now, ZoneOffset.UTC);

        transactions.executeWithoutResult(status -> {
            pageloads.insert(programId, request.clickId(), visitorKey,
                    request.url(), request.referer(), occurredAt);
            boolean matched = request.clickId() != null
                    && pageloads.markClickAttributable(request.clickId(), programId) > 0;
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("clickId", request.clickId());
            data.put("url", request.url());
            data.put("matchedClick", matched);
            liveEvents.publishAfterCommit(
                    new LiveEvent("PAGELOAD", now, programId, data));
        });
    }
}
