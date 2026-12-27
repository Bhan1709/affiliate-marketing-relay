package com.relay.attribution;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A shop asking Relay to reverse a sale it previously reported. */
public record ReversalRequest(
        @NotBlank @Size(max = 60) String program,
        @NotBlank @Size(max = 80) String eventType,
        @NotBlank @Size(max = 190) String orderRef) {
}
