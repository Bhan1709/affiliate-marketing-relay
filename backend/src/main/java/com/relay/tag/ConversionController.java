package com.relay.tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
public class ConversionController {
    private final ConversionIngestion ingestion;

    public ConversionController(ConversionIngestion ingestion) {
        this.ingestion = ingestion;
    }

    @PostMapping("/api/v1/conversions")
    public ResponseEntity<ConversionResponse> report(@Valid @RequestBody ConversionRequest request) {
        RecordedConversion result = ingestion.record(request);
        HttpStatus status = result.created() ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status)
                .body(new ConversionResponse(result.id(), result.orderRef(), result.status()));
    }
}
