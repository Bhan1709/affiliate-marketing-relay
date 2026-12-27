package com.relay.attribution;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.relay.catalog.CreditPolicy;
import com.relay.catalog.PayoutType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A made-up journey for the attribution simulator. Click IDs here only need to
 * be unique labels inside the request; they never touch the click table.
 */
public record SimulationRequest(
        @NotBlank @Size(max = 60) String program,
        @NotBlank @Size(max = 80) String eventType,
        CreditPolicy policy,
        @Min(1) @Max(365) Integer windowDays,
        @NotNull @DecimalMin("0.00") @Digits(integer = 14, fraction = 4) BigDecimal amount,
        @NotNull Instant occurredAt,
        @Size(max = 40) String clickId,
        @Size(max = 128) String visitorId,
        PayoutType payoutType,
        @DecimalMin("0.00") @Digits(integer = 14, fraction = 4) BigDecimal payoutValue,
        @Size(max = 20) List<@Valid ClickInput> clicks,
        @Size(max = 20) List<@Valid CartInput> cartTouches) {

    public record ClickInput(
            @NotBlank @Size(max = 40) String clickId,
            @NotNull Long partnerId,
            @Min(0) @Max(100_000) Integer priority,
            @Size(max = 128) String visitorId,
            @NotNull Instant clickedAt,
            Boolean bot,
            Boolean partnerActive) {
    }

    public record CartInput(
            @NotBlank @Size(max = 40) String clickId,
            @NotNull Instant occurredAt) {
    }
}
