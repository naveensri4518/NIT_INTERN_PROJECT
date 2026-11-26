package com.nexora.dto.audit;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

public final class AuditDtos {

    private AuditDtos() {
    }

    /**
     * One audit entry. beforeValues and afterValues are JSON objects, or null when the entry has no prior or
     * resulting state.
     */
    public record AuditLogResponse(
            Long id,
            Instant occurredAt,
            String username,
            String action,
            String entityType,
            String entityId,
            String details,
            String clientIp,
            JsonNode beforeValues,
            JsonNode afterValues) {
    }
}
