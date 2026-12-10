package com.ajoring.api.member;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByPublicId(UUID publicId);

    Optional<Member> findByUserId(Long userId);

    boolean existsByUserId(Long userId);

    Page<Member> findByKycStatus(KycStatus kycStatus, Pageable pageable);

    long countByKycStatus(KycStatus kycStatus);

    List<Member> findAllByOrderByCreatedAtAsc();

    /** The user id of every member, for a broadcast to all members. */
    @Query("select m.userId from Member m")
    List<Long> findAllMemberUserIds();

    /** Members whose birthday (month + day) falls on the given date, for auto-greetings. */
    @Query(value = "SELECT * FROM members WHERE EXTRACT(MONTH FROM date_of_birth) = :month "
            + "AND EXTRACT(DAY FROM date_of_birth) = :day", nativeQuery = true)
    List<Member> findByBirthday(int month, int day);

    /** Next value of the member-number sequence (for human-friendly member numbers). */
    @Query(value = "SELECT nextval('member_no_seq')", nativeQuery = true)
    long nextMemberNoSequence();
}
