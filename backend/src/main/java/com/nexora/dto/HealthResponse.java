package com.nexora.dto;

import java.time.Instant;

/**
 * Response body for GET /api/health.
 */
public record HealthResponse(String status, String application, Instant timestamp) {
}
