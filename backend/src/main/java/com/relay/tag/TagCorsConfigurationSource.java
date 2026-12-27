package com.relay.tag;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Builds a CORS policy per request. Only the exact allowed origin is reflected, never "*".
 * Not a Spring bean on purpose: Spring Boot auto-registers a global filter for any
 * CorsConfigurationSource bean, and we only want this on the public API.
 */
public class TagCorsConfigurationSource implements CorsConfigurationSource {

    private static final String PUBLIC_API_PREFIX = "/api/v1/";

    private final ShopOriginPolicy policy;
    private final long maxAgeSeconds;

    public TagCorsConfigurationSource(ShopOriginPolicy policy, long maxAgeSeconds) {
        this.policy = policy;
        this.maxAgeSeconds = maxAgeSeconds;
    }

     @Override
    public CorsConfiguration getCorsConfiguration(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null || !request.getRequestURI().startsWith(PUBLIC_API_PREFIX)) {
            return null;
        }
        if (!policy.isAllowed(origin)) {
            // An empty configuration is not "no policy": it makes Spring reject
            // this cross-origin request with 403 instead of letting it through.
            return new CorsConfiguration();
        }
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(origin));
        config.setAllowedMethods(List.of("POST", "OPTIONS"));
        config.setAllowedHeaders(List.of(HttpHeaders.CONTENT_TYPE));
        config.setAllowCredentials(false);
        config.setMaxAge(maxAgeSeconds);
        return config;
    }
}
