package com.ajoring.api.member;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface KycDocumentRepository extends JpaRepository<KycDocument, Long> {

    List<KycDocument> findByMemberIdOrderByUploadedAtDesc(Long memberId);

    Optional<KycDocument> findByIdAndMemberId(Long id, Long memberId);
}
