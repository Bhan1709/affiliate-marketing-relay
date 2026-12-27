package com.relay.tag;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.relay.catalog.CatalogLookup;
import com.relay.click.VisitorKey;
import com.relay.shared.InvalidRequestException;

@Service
public class PageloadIngestion {

    private final CatalogLookup catalog;
    private final PageloadRepository pageloads;
    private final VisitorKey visitorKeys;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public PageloadIngestion(CatalogLookup catalog, PageloadRepository pageloads,
                             VisitorKey visitorKeys, TransactionTemplate transactions,
                             Clock clock) {
        this.catalog = catalog;
        this.pageloads = pageloads;
        this.visitorKeys = visitorKeys;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void record(PageloadRequest request, String ipAddress, String userAgent) {
        long programId = catalog.findProgramIdBySlug(request.program())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown program '" + request.program() + "'"));
        String visitorKey = visitorKeys.from(request.visitorId(), ipAddress, userAgent);
        LocalDateTime occurredAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        transactions.executeWithoutResult(status -> {
            pageloads.insert(programId, request.clickId(), visitorKey,
                    request.url(), request.referer(), occurredAt);
            if (request.clickId() != null) {
                pageloads.markClickAttributable(request.clickId(), programId);
            }
        });
    }
}
