package com.nexora.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Authentication settings bound from {@code app.auth.*}.
 *
 * @param cookieSecure     send the session cookie only over HTTPS. Set false only for plain-HTTP local development.
 * @param maxFailedAttempts failed sign-ins before the account is locked
 * @param lockoutMinutes   how long an account stays locked after too many failures
 */
@Validated
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(boolean cookieSecure, int maxFailedAttempts, long lockoutMinutes) {
}
