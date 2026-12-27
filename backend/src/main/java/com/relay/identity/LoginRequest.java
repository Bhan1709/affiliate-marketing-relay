package com.relay.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank @Size(max = 190) String email,
        @NotBlank @Size(max = 200) String password) {
}
