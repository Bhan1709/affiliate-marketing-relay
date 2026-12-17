package com.relay.click;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "relay.click")
    public record ClickProperties(String secret, Duration dedupeWindow) {
}
