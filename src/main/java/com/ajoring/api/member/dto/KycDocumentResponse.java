package com.ajoring.api.member.dto;

import java.time.OffsetDateTime;

public record KycDocumentResponse(
        Long id,
        String type,
        String originalName,
        String contentType,
        long sizeBytes,
        OffsetDateTime uploadedAt
) {
}
