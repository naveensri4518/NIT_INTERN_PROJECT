package com.nexora.controller;

import com.nexora.dto.audit.AuditDtos.AuditLogResponse;
import com.nexora.dto.common.PageResponse;
import com.nexora.service.AuditService;
import com.nexora.service.AuditService.AuditSearch;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Audit trail, read-only. Auditors and administrators can read it. Nothing in the API can change or delete an entry,
 * and the database triggers block updates and deletes as well.
 */
@RestController
@RequestMapping("/api/audit-logs")
@PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
public class AuditLogController {

    private final AuditService audit;

    public AuditLogController(AuditService audit) {
        this.audit = audit;
    }

    /** Entries, newest first. Filter by entity, record id, user, action, or a date range (business days, IST). */
    @GetMapping
    public PageResponse<AuditLogResponse> list(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 50, sort = "occurredAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return audit.search(new AuditSearch(entityType, entityId, username, action, from, to), pageable);
    }

    /** Every entry for one record, oldest first, with the values before and after each change. */
    @GetMapping("/trail")
    public List<AuditLogResponse> trail(@RequestParam String entityType, @RequestParam String entityId) {
        return audit.trail(entityType, entityId);
    }
}
