package com.ajoring.api.member.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record MemberResponse(
        Long id,
        UUID publicId,
        String memberNo,
        Long userId,
        String firstName,
        String lastName,
        LocalDate dateOfBirth,
        String address,
        String bvnMasked,
        String kycStatus,
        String rejectionReason,
        Long reviewedBy,
        OffsetDateTime reviewedAt,
        OffsetDateTime createdAt
) {
}
