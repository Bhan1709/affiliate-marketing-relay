package com.relay.tag;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

@Configuration
public class TagCorsConfiguration {

    // One hour in seconds: how long a browser may cache a successful preflight.
    private static final long PREFLIGHT_MAX_AGE_SECONDS = 3600;

    @Bean
    public FilterRegistrationBean<CorsFilter> tagCorsFilter(ShopOriginPolicy policy) {
        CorsConfigurationSource source =
                new TagCorsConfigurationSource(policy, PREFLIGHT_MAX_AGE_SECONDS);
        FilterRegistrationBean<CorsFilter> registration =
                new FilterRegistrationBean<>(new CorsFilter(source));
        registration.setName("tagCorsFilter");
        registration.addUrlPatterns("/api/v1/*");
        return registration;
    }
}
