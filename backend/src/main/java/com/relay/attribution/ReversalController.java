package com.relay.attribution;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.relay.catalog.CatalogLookup;
import com.relay.shared.InvalidRequestException;

import jakarta.validation.Valid;

@RestController
public class ReversalController {

    private final CatalogLookup catalog;
    private final AttributionRepository repository;
    private final ConversionReversal reversals;

    public ReversalController(CatalogLookup catalog, AttributionRepository repository,
                              ConversionReversal reversals) {
        this.catalog = catalog;
        this.repository = repository;
        this.reversals = reversals;
    }

    @PostMapping("/api/v1/conversions/reverse")
    public ResponseEntity<Void> reverse(@Valid @RequestBody ReversalRequest request) {
        long programId = catalog.findProgramIdBySlug(request.program())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown program '" + request.program() + "'"));
        long eventTypeId = catalog.findEventTypeId(programId, request.eventType())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown event type '" + request.eventType() + "' for this program"));
        long conversionId = repository
                .findConversionIdByOrder(programId, eventTypeId, request.orderRef())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown conversion '" + request.orderRef() + "'"));
        reversals.reverse(conversionId);
        return ResponseEntity.noContent().build();
    }
}
