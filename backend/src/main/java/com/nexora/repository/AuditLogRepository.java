package com.nexora.repository;

import com.nexora.entity.AuditLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<AuditLog> {

    /** Audit entries for one record, oldest first. The audit trail for a document is read this way. */
    List<AuditLog> findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc(String entityType, String entityId);
}