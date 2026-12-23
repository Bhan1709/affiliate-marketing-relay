package com.relay.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

public class CachingTrackingLinkLookupTest {
     private static final TrackingLink LINK = new TrackingLink(
            1, 1, 1, 1, "https://example.com/jackets/alpine", "spring-launch");

    private final TrackingLinkLookup delegate = mock(TrackingLinkLookup.class);
    private final AtomicLong nanos = new AtomicLong();
    private final Cache<String, TrackingLink> cache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(60))
            .ticker(nanos::get)
            .build();
    private final CachingTrackingLinkLookup lookup = new CachingTrackingLinkLookup(delegate, cache);

    @Test
    void asksTheDatabaseOnceAndThenServesFromMemory() {
        given(delegate.findActiveByToken("demoAcme0001")).willReturn(Optional.of(LINK));

        Optional<TrackingLink> first = lookup.findActiveByToken("demoAcme0001");
        Optional<TrackingLink> second = lookup.findActiveByToken("demoAcme0001");

        assertThat(first).contains(LINK);
        assertThat(second).contains(LINK);
        verify(delegate, times(1)).findActiveByToken("demoAcme0001");
    }

    @Test
    void doesNotCacheUnknownTokens() {
        given(delegate.findActiveByToken("madeUpToken1")).willReturn(Optional.empty());

        lookup.findActiveByToken("madeUpToken1");
        lookup.findActiveByToken("madeUpToken1");

        verify(delegate, times(2)).findActiveByToken("madeUpToken1");
    }

    @Test
    void asksAgainAfterTheTtlHasPassed() {
        given(delegate.findActiveByToken("demoAcme0001")).willReturn(Optional.of(LINK));

        lookup.findActiveByToken("demoAcme0001");
        nanos.addAndGet(Duration.ofSeconds(61).toNanos());
        lookup.findActiveByToken("demoAcme0001");

        verify(delegate, times(2)).findActiveByToken("demoAcme0001");
    }

    @Test
    void differentTokensAreCachedSeparately() {
        TrackingLink other = new TrackingLink(
                2, 1, 2, 1, "https://example.com/other", null);
        given(delegate.findActiveByToken("demoAcme0001")).willReturn(Optional.of(LINK));
        given(delegate.findActiveByToken("demoAcme0002")).willReturn(Optional.of(other));

        assertThat(lookup.findActiveByToken("demoAcme0001")).contains(LINK);
        assertThat(lookup.findActiveByToken("demoAcme0002")).contains(other);
        assertThat(lookup.findActiveByToken("demoAcme0001")).contains(LINK);

        verify(delegate, times(1)).findActiveByToken("demoAcme0001");
        verify(delegate, times(1)).findActiveByToken("demoAcme0002");
    }
}
