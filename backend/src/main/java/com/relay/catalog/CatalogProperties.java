package com.relay.catalog;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the catalog module, bound from {@code relay.catalog.*}.
 *
 * @param linkCacheTtl     how long a looked-up link may be served from memory
 * @param linkCacheMaxSize most links kept in memory at once
 */
@ConfigurationProperties(prefix = "relay.catalog")
public record CatalogProperties (Duration linkCacheTtl, int linkCacheMaxSize) {
    public CatalogProperties {
        if (linkCacheTtl == null || linkCacheTtl.toSeconds() < 1) {
            throw new IllegalArgumentException(
                    "relay.catalog.link-cache-ttl must be at least one second, got " + linkCacheTtl);
        }
        if (linkCacheMaxSize < 1) {
            throw new IllegalArgumentException(
                    "relay.catalog.link-cache-max-size must be positive, got " + linkCacheMaxSize);
        }
    }
}
