package com.ajoring.api.audit.dto;

import java.time.OffsetDateTime;

/**
 * One audit record as shown by the admin audit viewer. Before/after snapshots
 * are carried as raw JSON strings so the client can render them as-is.
 */
public record AuditLogResponse(
        Long id,
        Long actorUserId,
        String actorEmail,
        String action,
        String entityType,
        Long entityId,
        String beforeState,
        String afterState,
        String ip,
        String requestId,
        OffsetDateTime createdAt
) {
}
