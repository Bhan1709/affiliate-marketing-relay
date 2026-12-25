package com.relay.tag;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the browser tag, bound from {@code relay.tag.*}.
 *
 * @param localOrigins extra origins allowed only by the local profile, such as the demo shop
 */
@ConfigurationProperties(prefix = "relay.tag")
public record TagProperties(List<String> localOrigins) {

    public TagProperties {
        localOrigins = localOrigins == null ? List.of() : List.copyOf(localOrigins);
    }
}
