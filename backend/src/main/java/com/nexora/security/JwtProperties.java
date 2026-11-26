package com.nexora.security;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * JWT settings bound from {@code app.jwt.*}.
 *
 * @param secret            HMAC signing key. Must be at least 32 bytes (256 bits). Set via JWT_SECRET.
 * @param expirationMinutes token lifetime in minutes.
 */
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        @NotBlank String secret,
        @Positive long expirationMinutes) {
}
