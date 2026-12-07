package com.ajoring.api.member.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public record MemberResponse(
        Long id,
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
