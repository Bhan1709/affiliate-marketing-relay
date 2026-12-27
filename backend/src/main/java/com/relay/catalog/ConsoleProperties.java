package com.relay.catalog;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the console, bound from {@code relay.console.*}.
 *
 * @param publicBaseUrl origin used to build link URLs and tag snippets
 */
@ConfigurationProperties(prefix = "relay.console")
public record ConsoleProperties(String publicBaseUrl) {
    public ConsoleProperties {
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
            throw new IllegalArgumentException("relay.console.public-base-url must not be blank");
        }
    }

    public String baseUrl() {
        String trimmed = publicBaseUrl.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
