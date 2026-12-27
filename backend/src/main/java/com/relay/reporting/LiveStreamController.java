package com.relay.reporting;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.relay.catalog.CatalogLookup;
import com.relay.identity.IdentityService;

@RestController
public class LiveStreamController {

    private final IdentityService identity;
    private final LiveEvents liveEvents;
    private final CatalogLookup catalog;

    public LiveStreamController(IdentityService identity, LiveEvents liveEvents,
                                CatalogLookup catalog) {
        this.identity = identity;
        this.liveEvents = liveEvents;
        this.catalog = catalog;
    }

    /**
     * The browser's EventSource cannot send an Authorization header, so this
     * endpoint accepts a short-lived stream token in the query string instead of
     * the normal login token.
     */
    @GetMapping("/api/v1/stream/events")
    public ResponseEntity<?> events(@RequestParam(required = false) String token,
                                    @RequestParam(required = false) String program) {
        if (identity.authenticateStream(token).isEmpty()) {
            return problem(HttpStatus.UNAUTHORIZED, "Unauthorized",
                    "Stream token is missing or expired");
        }
        Long programId = null;
        if (program != null && !program.isBlank()) {
            programId = catalog.findProgramIdBySlug(program.trim()).orElse(null);
            if (programId == null) {
                return problem(HttpStatus.NOT_FOUND, "Not found",
                        "Unknown program '" + program + "'");
            }
        }
        SseEmitter emitter = liveEvents.subscribe(programId);
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .cacheControl(CacheControl.noCache())
                .body(emitter);
    }

    private static ResponseEntity<Map<String, Object>> problem(HttpStatus status, String title,
                                                                String detail) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("status", status.value());
        body.put("detail", detail);
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }
}
