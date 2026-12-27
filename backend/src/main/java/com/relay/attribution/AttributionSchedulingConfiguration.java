package com.relay.attribution;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on the half-second worker. Tests and tooling can switch scheduling off
 * while still invoking the worker bean directly.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
        prefix = "relay.attribution.worker",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class AttributionSchedulingConfiguration {
}
