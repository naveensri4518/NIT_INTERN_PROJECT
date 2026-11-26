package com.nexora.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.dto.audit.AuditDtos.AuditLogResponse;
import com.nexora.dto.common.PageResponse;
import com.nexora.entity.AuditLog;
import com.nexora.repository.AuditLogRepository;
import com.nexora.repository.UserRepository;
import com.nexora.security.Access;
import com.nexora.util.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Writes the append-only audit trail. Entries join the caller's transaction, so an audit row is committed only
 * when the operation it describes is committed.
 *
 * <p>A change entry carries the field values before and after the change, as JSON. Creations have no before values.
 * Use {@link #recordChange} for business transactions, so that the change can be traced later.
 */
@Service
public class AuditService {

    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final AuditLogRepository auditLogs;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogs, UserRepository userRepository, ObjectMapper objectMapper) {
        this.auditLogs = auditLogs;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    /** Records an action performed by the signed-in user (or the system account when none is signed in). */
    @Transactional
    public void record(String action, String entityType, String entityId, String details) {
        String actor = SecurityUtils.currentUsername().orElse(CurrentUserService.SYSTEM_USERNAME);
        write(actor, action, entityType, entityId, details, null, null);
    }

    /** Records an action for an explicit actor. Used for sign-in events, where no security context exists yet. */
    @Transactional
    public void record(String actorUsername, String action, String entityType, String entityId, String details) {
        write(actorUsername, action, entityType, entityId, details, null, null);
    }

    /**
     * Records a change to a business record with the values before and after it. Pass null before for a creation.
     * Only the fields that matter for the record should be passed. Maps must hold JSON-friendly values.
     */
    @Transactional
    public void recordChange(String action, String entityType, String entityId, String details,
                             Map<String, ?> before, Map<String, ?> after) {
        String actor = SecurityUtils.currentUsername().orElse(CurrentUserService.SYSTEM_USERNAME);
        write(actor, action, entityType, entityId, details, before, after);
    }

    private void write(String actorUsername, String action, String entityType, String entityId, String details,
                       Map<String, ?> before, Map<String, ?> after) {
        AuditLog entry = new AuditLog();
        entry.setOccurredAt(Instant.now());
        entry.setUsername(actorUsername);
        entry.setUser(userRepository.findByUsername(actorUsername).orElse(null));
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setDetails(details);
        entry.setClientIp(currentClientIp());
        entry.setBeforeValues(toJson(before));
        entry.setAfterValues(toJson(after));
        auditLogs.save(entry);
    }

    private String toJson(Map<String, ?> values) {
        if (values == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Audit values could not be serialised", ex);
        }
    }

    /** Filtered audit entries, newest first when sorted by occurredAt. Dates are business days in IST. */
    @PreAuthorize(Access.AUDIT_READERS)
    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(AuditSearch search, Pageable pageable) {
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            if (search.entityType() != null) {
                conditions.add(cb.equal(root.get("entityType"), search.entityType()));
            }
            if (search.entityId() != null) {
                conditions.add(cb.equal(root.get("entityId"), search.entityId()));
            }
            if (search.username() != null) {
                conditions.add(cb.equal(root.get("username"), search.username()));
            }
            if (search.action() != null) {
                conditions.add(cb.equal(root.get("action"), search.action()));
            }
            if (search.from() != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), startOf(search.from())));
            }
            if (search.to() != null) {
                conditions.add(cb.lessThan(root.get("occurredAt"), startOf(search.to().plusDays(1))));
            }
            return cb.and(conditions.toArray(new Predicate[0]));
        };
        return PageResponse.from(auditLogs.findAll(spec, pageable).map(this::toResponse));
    }

    /** Every entry for one record, oldest first. This is the trail of an invoice, a run or any other record. */
    @PreAuthorize(Access.AUDIT_READERS)
    @Transactional(readOnly = true)
    public List<AuditLogResponse> trail(String entityType, String entityId) {
        return auditLogs.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc(entityType, entityId).stream()
                .map(this::toResponse)
                .toList();
    }

    /** Filters for the audit list. Any null field is not filtered. */
    public record AuditSearch(String entityType, String entityId, String username, String action,
                              LocalDate from, LocalDate to) {
    }

    private static Instant startOf(LocalDate day) {
        return day.atStartOfDay(BUSINESS_ZONE).toInstant();
    }

    private AuditLogResponse toResponse(AuditLog log) {
        return new AuditLogResponse(log.getId(), log.getOccurredAt(), log.getUsername(), log.getAction(),
                log.getEntityType(), log.getEntityId(), log.getDetails(), log.getClientIp(),
                parse(log.getBeforeValues()), parse(log.getAfterValues()));
    }

    private JsonNode parse(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored audit values are not valid JSON", ex);
        }
    }

    private String currentClientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            return request.getRemoteAddr();
        }
        return null;
    }
}
