package com.relay.catalog;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

@Component
@Primary
public class CachingTrackingLinkLookup implements TrackingLinkLookup {
    private final TrackingLinkLookup delegate;
    private final Cache<String, TrackingLink> cache;
    
    @Autowired
    public CachingTrackingLinkLookup(JdbcTrackingLinkLookup delegate,
                                     CatalogProperties properties) {
        this(delegate, Caffeine.newBuilder()
                .maximumSize(properties.linkCacheMaxSize())
                .expireAfterWrite(properties.linkCacheTtl())
                .build());
    }

    CachingTrackingLinkLookup(TrackingLinkLookup delegate, Cache<String, TrackingLink> cache) {
        this.delegate = delegate;
        this.cache = cache;
    }

    @Override
    public Optional<TrackingLink> findActiveByToken(String token) {
        TrackingLink cached = cache.getIfPresent(token);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<TrackingLink> found = delegate.findActiveByToken(token);
        found.ifPresent(link -> cache.put(token, link));
        return found;
    }
}
