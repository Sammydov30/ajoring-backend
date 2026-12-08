package com.ajoring.api.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * The audit viewer searches through {@link JpaSpecificationExecutor}: the
 * service builds a Specification with a predicate only for each filter that is
 * present, which avoids binding untyped null parameters (PostgreSQL cannot infer
 * the type of a null timestamp in a {@code :p is null} test).
 */
public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    Page<AuditLog> findByEntityTypeAndEntityId(String entityType, Long entityId, Pageable pageable);
}
