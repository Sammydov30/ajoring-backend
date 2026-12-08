package com.ajoring.api.member;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByUserId(Long userId);

    boolean existsByUserId(Long userId);

    Page<Member> findByKycStatus(KycStatus kycStatus, Pageable pageable);

    long countByKycStatus(KycStatus kycStatus);

    List<Member> findAllByOrderByCreatedAtAsc();

    /** Next value of the member-number sequence (for human-friendly member numbers). */
    @Query(value = "SELECT nextval('member_no_seq')", nativeQuery = true)
    long nextMemberNoSequence();
}
