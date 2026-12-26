package com.relay.tag;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
public class PageloadController {

    private final PageloadIngestion ingestion;

    public PageloadController(PageloadIngestion ingestion) {
        this.ingestion = ingestion;
    }

    @PostMapping("/api/v1/pageload")
    public ResponseEntity<Void> record(
            @Valid @RequestBody PageloadRequest request,
            @RequestHeader(name = "User-Agent", required = false) String userAgent,
            HttpServletRequest http) {
        ingestion.record(request, http.getRemoteAddr(), userAgent);
        return ResponseEntity.noContent().build();
    }
}
