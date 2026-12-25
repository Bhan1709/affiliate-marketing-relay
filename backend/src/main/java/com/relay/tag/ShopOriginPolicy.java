package com.relay.tag;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.relay.catalog.CatalogLookup;

/** Decides which website origins may call the public tracking API. */
@Component
public class ShopOriginPolicy {

    private final CatalogLookup catalog;
    private final TagProperties properties;

    public ShopOriginPolicy(CatalogLookup catalog, TagProperties properties) {
        this.catalog = catalog;
        this.properties = properties;
    }

    public boolean isAllowed(String origin) {
        if (origin == null || origin.isBlank()) {
            return false;
        }
        if (properties.localOrigins().contains(origin)) {
            return true;
        }
        URI uri;
        try {
            uri = new URI(origin);
        } catch (URISyntaxException invalid) {
            return false;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || uri.getHost() == null
                || uri.getRawUserInfo() != null
                || (uri.getRawPath() != null && !uri.getRawPath().isEmpty())
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null) {
            return false;
        }
        return catalog.isRegisteredSiteDomain(uri.getHost().toLowerCase(Locale.ROOT));
    }
}
