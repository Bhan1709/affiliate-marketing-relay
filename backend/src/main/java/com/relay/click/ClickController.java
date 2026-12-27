package com.relay.click;


import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import com.relay.catalog.TrackingLink;
import com.relay.catalog.TrackingLinkLookup;
import com.relay.reporting.LiveEvent;
import com.relay.reporting.LiveEvents;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;


@RestController
public class ClickController {
    private static final Logger log = LoggerFactory.getLogger(ClickController.class);
    
    private final TrackingLinkLookup trackingLinks;
    private final ClickRepository clicks;
    private final ClickIdService clickIds;
    private final VisitorKey visitorKeys;
    private final DedupeWindow dedupeWindow;
    private final Clock clock;
    private final LiveEvents liveEvents;

    public ClickController(TrackingLinkLookup trackingLinks,
                           ClickRepository clicks,
                           ClickIdService clickIds,
                           VisitorKey visitorKeys,
                           DedupeWindow dedupeWindow,
                           Clock clock,
                           LiveEvents liveEvents) {
        this.trackingLinks = trackingLinks;
        this.clicks = clicks;
        this.clickIds = clickIds;
        this.visitorKeys = visitorKeys;
        this.dedupeWindow = dedupeWindow;
        this.clock = clock;
        this.liveEvents = liveEvents;
    }
    
    @GetMapping("/c/{token}")
    public ResponseEntity<Void> redirect(
            @PathVariable String token,
            @RequestHeader(name = "Referer", required = false) String referer,
            @RequestHeader(name = "User-Agent", required = false) String userAgent,
            @CookieValue(name = "relay_pid", required = false) String profileId,
            HttpServletRequest request) {

        Optional<TrackingLink> found = trackingLinks.findActiveByToken(token);
        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        TrackingLink link = found.get();

        Instant now = clock.instant();
        NewClick click = new NewClick(
                clickIds.mint(),
                link.programId(),
                link.partnerId(),
                link.id(),
                visitorKeys.from(profileId, request.getRemoteAddr(), userAgent),
                link.destinationUrl(),
                referer,
                userAgent,
                dedupeWindow.bucketOf(now),
                now);

        String clickId;
        try {
            clickId = clicks.insertOrReuse(click);
        } catch (RuntimeException failure) {
            log.warn("Could not record a click for token {}, redirecting without relaycid", token, failure);
            return redirectTo(link.destinationUrl(), null);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("clickId", clickId);
        data.put("partnerId", link.partnerId());
        data.put("trackingLinkId", link.id());
        data.put("destinationUrl", link.destinationUrl());
        data.put("campaign", link.campaign());
        liveEvents.publishAfterCommit(new LiveEvent("CLICK", now, link.programId(), data));
        return redirectTo(link.destinationUrl(), clickId);
    }

    private ResponseEntity<Void> redirectTo(String destination, String clickId) {
        UriComponentsBuilder location = UriComponentsBuilder.fromUriString(destination);
        if (clickId != null) {
            location.queryParam("relaycid", clickId);
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(location.build(true).toUri())
                .build();
    }
}
