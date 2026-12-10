package com.ajoring.api.member;

import com.ajoring.api.audit.AuditService;
import com.ajoring.api.auth.UserDirectory;
import com.ajoring.api.auth.UserDirectory.UserContact;
import com.ajoring.api.member.dto.CreateMemberRequest;
import com.ajoring.api.member.dto.MemberResponse;
import com.ajoring.api.member.dto.UpdateMemberRequest;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ConflictException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.event.KycReviewedEvent;
import com.ajoring.api.shared.security.AesGcmCrypto;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class MemberService {

    private static final Set<String> STAFF_ROLES = Set.of("TELLER", "LOAN_OFFICER", "ADMIN", "AUDITOR");

    private final MemberRepository members;
    private final MemberMapper mapper;
    private final AesGcmCrypto crypto;
    private final AuditService audit;
    private final UserDirectory userDirectory;
    private final ApplicationEventPublisher events;

    public MemberService(MemberRepository members, MemberMapper mapper, AesGcmCrypto crypto,
                         AuditService audit, UserDirectory userDirectory, ApplicationEventPublisher events) {
        this.members = members;
        this.mapper = mapper;
        this.crypto = crypto;
        this.audit = audit;
        this.userDirectory = userDirectory;
        this.events = events;
    }

    @Transactional
    public MemberResponse createMyProfile(AuthPrincipal caller, CreateMemberRequest request) {
        if (members.existsByUserId(caller.userId())) {
            throw new ConflictException("A member profile already exists for this user");
        }
        Member member = Member.create(
                caller.userId(),
                generateMemberNo(),
                request.firstName(),
                request.lastName(),
                request.dateOfBirth(),
                request.address());
        applyBvn(member, request.bvn());
        members.save(member);
        return mapper.toResponse(member);
    }

    @Transactional(readOnly = true)
    public MemberResponse getMyProfile(AuthPrincipal caller) {
        return mapper.toResponse(requireOwnProfile(caller));
    }

    @Transactional
    public MemberResponse updateMyProfile(AuthPrincipal caller, UpdateMemberRequest request) {
        Member member = requireOwnProfile(caller);
        member.updateProfile(request.firstName(), request.lastName(), request.dateOfBirth(), request.address());
        if (request.bvn() != null && !request.bvn().isBlank()) {
            applyBvn(member, request.bvn());
        }
        return mapper.toResponse(member);
    }

    @Transactional(readOnly = true)
    public MemberResponse getMember(AuthPrincipal caller, UUID publicId) {
        return mapper.toResponse(requireAccessibleMember(caller, publicId));
    }

    /**
     * Loads a member the caller may access (its owner, or any staff member),
     * returning the entity. Shared by the member and KYC-document services so
     * the ownership rule lives in exactly one place.
     */
    @Transactional(readOnly = true)
    public Member requireAccessibleMember(AuthPrincipal caller, UUID publicId) {
        Member member = members.findByPublicId(publicId)
                .orElseThrow(() -> new NotFoundException("Member not found"));
        if (!member.getUserId().equals(caller.userId()) && !isStaff(caller)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You may only access your own member profile");
        }
        return member;
    }

    /** Resolve a member's internal id from its public reference (staff lookups). */
    @Transactional(readOnly = true)
    public Long requireMemberIdByPublicId(UUID publicId) {
        return members.findByPublicId(publicId).map(Member::getId)
                .orElseThrow(() -> new NotFoundException("Member not found"));
    }

    @PreAuthorize("hasAnyRole('TELLER','LOAN_OFFICER','ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public PageResponse<MemberResponse> listMembers(KycStatus status, Pageable pageable) {
        Page<Member> page = (status == null)
                ? members.findAll(pageable)
                : members.findByKycStatus(status, pageable);
        return PageResponse.from(page.map(mapper::toResponse));
    }

    /** Membership counts for the admin member-portfolio report. */
    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public MemberStats memberStats() {
        return new MemberStats(
                members.count(),
                members.countByKycStatus(KycStatus.PENDING),
                members.countByKycStatus(KycStatus.APPROVED),
                members.countByKycStatus(KycStatus.REJECTED));
    }

    /** Every member, oldest first, for a CSV export. Read-only, compliance roles. */
    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public List<MemberResponse> exportMembers() {
        return members.findAllByOrderByCreatedAtAsc().stream().map(mapper::toResponse).toList();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public MemberResponse approve(AuthPrincipal caller, UUID publicId) {
        Member member = members.findByPublicId(publicId)
                .orElseThrow(() -> new NotFoundException("Member not found"));
        Map<String, Object> before = Map.of("kycStatus", member.getKycStatus().name());
        member.approve(caller.userId());
        audit.record(caller.userId(), "KYC_APPROVE", "member", member.getId(),
                before, Map.of("kycStatus", member.getKycStatus().name()));
        publishReviewed(member, true, null);
        return mapper.toResponse(member);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public MemberResponse reject(AuthPrincipal caller, UUID publicId, String reason) {
        Member member = members.findByPublicId(publicId)
                .orElseThrow(() -> new NotFoundException("Member not found"));
        Map<String, Object> before = Map.of("kycStatus", member.getKycStatus().name());
        member.reject(caller.userId(), reason);
        audit.record(caller.userId(), "KYC_REJECT", "member", member.getId(),
                before, Map.of("kycStatus", member.getKycStatus().name(), "reason", reason));
        publishReviewed(member, false, reason);
        return mapper.toResponse(member);
    }

    // --- helpers ---

    /** Look up the member's contact details and announce the KYC decision for notification. */
    private void publishReviewed(Member member, boolean approved, String reason) {
        UserContact contact = userDirectory.getContact(member.getUserId());
        events.publishEvent(new KycReviewedEvent(
                contact.userId(), contact.email(), contact.phone(), approved, reason));
    }

    private Member requireOwnProfile(AuthPrincipal caller) {
        return members.findByUserId(caller.userId())
                .orElseThrow(() -> new NotFoundException("You have no member profile yet"));
    }

    private void applyBvn(Member member, String bvn) {
        if (bvn == null || bvn.isBlank()) return;
        member.setBvn(crypto.encrypt(bvn), bvn.substring(bvn.length() - 4));
    }

    private String generateMemberNo() {
        return "AJO" + String.format("%06d", members.nextMemberNoSequence());
    }

    private static boolean isStaff(AuthPrincipal caller) {
        return caller.roles().stream().anyMatch(STAFF_ROLES::contains);
    }
}
