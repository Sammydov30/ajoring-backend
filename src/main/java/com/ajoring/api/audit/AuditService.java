package com.ajoring.api.audit;

import com.ajoring.api.audit.dto.AuditLogResponse;
import com.ajoring.api.shared.web.PageResponse;
import com.ajoring.api.shared.web.RequestIdFilter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes business audit records. Public contract of the {@code audit} module;
 * other modules call this, never the repository. Runs in the caller's
 * transaction so the audit row commits with the change it describes.
 */
@Service
public class AuditService {

    private final AuditLogRepository repository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public void record(Long actorUserId, String action, String entityType, Long entityId,
                       Object before, Object after) {
        AuditLog entry = AuditLog.of(
                actorUserId, action, entityType, entityId,
                toJson(before), toJson(after), currentIp(), MDC.get(RequestIdFilter.MDC_KEY));
        repository.save(entry);
    }

    /**
     * The admin audit viewer. Every filter is optional (null means "any"), and
     * results are paged and ordered by the caller's Pageable. Read-only and
     * restricted to compliance roles.
     */
    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(Long actorUserId, String action, String entityType,
                                                 OffsetDateTime from, OffsetDateTime to, Pageable pageable) {
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> where = new ArrayList<>();
            if (actorUserId != null) {
                where.add(cb.equal(root.get("actorUserId"), actorUserId));
            }
            if (action != null) {
                where.add(cb.equal(root.get("action"), action));
            }
            if (entityType != null) {
                where.add(cb.equal(root.get("entityType"), entityType));
            }
            if (from != null) {
                where.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                where.add(cb.lessThan(root.get("createdAt"), to));
            }
            return cb.and(where.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return PageResponse.from(repository.findAll(spec, pageable).map(AuditService::toResponse));
    }

    private static AuditLogResponse toResponse(AuditLog a) {
        return new AuditLogResponse(
                a.getId(), a.getActorUserId(), a.getAction(), a.getEntityType(), a.getEntityId(),
                a.getBeforeState(), a.getAfterState(), a.getIp(), a.getRequestId(), a.getCreatedAt());
    }

    private String toJson(Object value) {
        if (value == null) return null;
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "{\"_error\":\"could not serialize audit payload\"}";
        }
    }

    private static String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return null;
    }
}
