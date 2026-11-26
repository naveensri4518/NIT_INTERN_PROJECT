package com.nexora.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables scheduled housekeeping, such as purging expired token revocations. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
