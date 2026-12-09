package com.ajoring.api.member;

import com.ajoring.api.member.dto.KycDocumentResponse;
import com.ajoring.api.member.dto.MemberResponse;
import org.springframework.stereotype.Component;

/** Entity → DTO conversion. BVN is shown masked (never decrypted for responses). */
@Component
public class MemberMapper {

    public MemberResponse toResponse(Member member) {
        return new MemberResponse(
                member.getId(),
                member.getPublicId(),
                member.getMemberNo(),
                member.getUserId(),
                member.getFirstName(),
                member.getLastName(),
                member.getDateOfBirth(),
                member.getAddress(),
                maskBvn(member.getBvnLast4()),
                member.getKycStatus().name(),
                member.getRejectionReason(),
                member.getReviewedBy(),
                member.getReviewedAt(),
                member.getCreatedAt());
    }

    public KycDocumentResponse toResponse(KycDocument document) {
        return new KycDocumentResponse(
                document.getId(),
                document.getType().name(),
                document.getOriginalName(),
                document.getContentType(),
                document.getSizeBytes(),
                document.getUploadedAt());
    }

    private static String maskBvn(String last4) {
        return last4 == null ? null : "*******" + last4;
    }
}
