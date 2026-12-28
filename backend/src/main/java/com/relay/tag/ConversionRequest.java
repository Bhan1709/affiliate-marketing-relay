package com.relay.tag;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The body of a sale report from the tag or the shop's server. */
public record ConversionRequest (
        @NotBlank @Size(max = 60) String program,
        @NotBlank @Size(max = 80) String eventType,
        @NotBlank @Size(max = 190) String orderRef,
        @NotNull @DecimalMin("0.00") @Digits(integer = 14, fraction = 4) BigDecimal amount,
        @NotBlank
        @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter upper-case currency code")
        String currency,
        @Pattern(regexp = "[0-9A-Z]{26}\\.[A-Za-z0-9_-]{6}", message = "must look like a relay click ID")
        String clickId,
        @Size(max = 128) String visitorId,
        Instant occurredAt,
        @Size(max = 100) List<@Valid Item> items,
        @Pattern(regexp = "TAG|SERVER", message = "must be TAG or SERVER")
        String source) {

    public record Item(
            @NotBlank @Size(max = 120) String sku,
            @NotNull @Min(1) @Max(100_000) Integer quantity,
            @NotNull @DecimalMin("0.00") @Digits(integer = 14, fraction = 4) BigDecimal price) {
    }
}

