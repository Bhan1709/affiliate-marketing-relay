package com.relay.click;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings for the click path, bound from {@code relay.click.*}.
 *
 * @param secret       key used to sign click IDs and hash visitor fingerprints
 * @param dedupeWindow how long two identical clicks count as one visit
 */
@ConfigurationProperties(prefix = "relay.click")
    public record ClickProperties(String secret, Duration dedupeWindow) {
}
