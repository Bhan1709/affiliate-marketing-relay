package com.relay.identity;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for console authentication, bound from {@code relay.identity.*}.
 *
 * @param sessionTtl how long a login token works
 * @param streamTtl  how long a live-feed ticket works
 */
@ConfigurationProperties(prefix = "relay.identity")
public record IdentityProperties(Duration sessionTtl, Duration streamTtl) {
    public IdentityProperties {
        if (sessionTtl == null || sessionTtl.toSeconds() < 60) {
            throw new IllegalArgumentException(
                    "relay.identity.session-ttl must be at least one minute, got " + sessionTtl);
        }
        if (streamTtl == null || streamTtl.toSeconds() < 5 || streamTtl.toSeconds() > 300) {
            throw new IllegalArgumentException(
                    "relay.identity.stream-ttl must be between 5 seconds and 5 minutes, got "
                            + streamTtl);
        }
    }
}
