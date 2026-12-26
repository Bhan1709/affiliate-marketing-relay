package com.relay.tag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A page view reported by the browser tag. */
public record PageloadRequest(
        @NotBlank @Size(max = 60) String program,
        @Pattern(regexp = "[0-9A-Z]{26}\\.[A-Za-z0-9_-]{6}", message = "must look like a relay click ID")
        String clickId,
        @NotBlank @Size(max = 128) String visitorId,
        @NotBlank @Size(max = 2048) String url,
        @Size(max = 1024) String referer) {
}