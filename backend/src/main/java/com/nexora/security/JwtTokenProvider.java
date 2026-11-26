package com.nexora.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * Issues and parses HMAC-SHA256 signed JWTs.
 *
 * <p>Tokens carry only identity: subject (username), jti (unique token ID, used for logout), tv (token version),
 * iat and exp. Roles are never trusted from the token. The authentication filter loads roles and account state from
 * the database on every request, so role changes and deactivations take effect immediately.
 */
@Component
public class JwtTokenProvider {

    static final String TOKEN_VERSION_CLAIM = "tv";
    private static final int MIN_KEY_BYTES = 32;

    private final SecretKey key;
    private final Duration validity;

    public JwtTokenProvider(JwtProperties properties) {
        byte[] keyBytes = properties.secret().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("JWT_SECRET must be at least " + MIN_KEY_BYTES + " bytes (256 bits)");
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.validity = Duration.ofMinutes(properties.expirationMinutes());
    }

    public String generateToken(String subject, int tokenVersion) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(subject)
                .claim(TOKEN_VERSION_CLAIM, tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(validity)))
                .signWith(key)
                .compact();
    }

    /**
     * Verifies signature, algorithm and expiry, then returns the claims.
     *
     * @throws io.jsonwebtoken.JwtException if the token is malformed, tampered with, or expired
     */
    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public Duration validity() {
        return validity;
    }
}
