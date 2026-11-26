package com.nexora.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Benchmark seed settings bound from {@code app.seed.*}.
 *
 * @param enabled      when true, loads the NIT benchmark scenario into an empty database
 * @param userPassword password for the demo accounts created by the seed; required when enabled
 */
@Validated
@ConfigurationProperties(prefix = "app.seed")
public record SeedProperties(boolean enabled, String userPassword) {
}
