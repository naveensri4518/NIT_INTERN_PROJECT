package com.nexora.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The seller's details, printed on every invoice. Values come from app.company in application.yml and the environment.
 * The GSTIN in the default configuration is a format-valid placeholder. Set COMPANY_GSTIN before issuing invoices.
 */
@ConfigurationProperties(prefix = "app.company")
public record CompanyProperties(
        String name,
        String gstin,
        String address,
        String stateCode,
        String stateName) {
}