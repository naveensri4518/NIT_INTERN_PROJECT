package com.nexora.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** Fills createdAt and updatedAt on BaseEntity subclasses. Entities exist now, so auditing can be enabled. */
@Configuration
@EnableJpaAuditing
public class JpaConfig {
}
