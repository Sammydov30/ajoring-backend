package com.ajoring.api.member;

import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ConflictException;
import com.ajoring.api.shared.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A member's profile and KYC state. References the owning user by id only
 * (no cross-module entity relation). The KYC state machine and maker-checker
 * rule are enforced here, not in controllers.
 */
@Entity
@Table(name = "members")
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @Column(name = "user_id", nullable = false, unique = true, updatable = false)
    private Long userId;

    @Column(name = "member_no", nullable = false, unique = true, updatable = false)
    private String memberNo;

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false)
    private String lastName;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column
    private String address;

    @Column(name = "bvn_encrypted")
    private String bvnEncrypted;

    @Column(name = "bvn_last4", length = 4)
    private String bvnLast4;

    @Enumerated(EnumType.STRING)
    @Column(name = "kyc_status", nullable = false)
    private KycStatus kycStatus = KycStatus.PENDING;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    protected Member() {
        // for JPA
    }

    private Member(Long userId, String memberNo, String firstName, String lastName,
                   LocalDate dateOfBirth, String address) {
        this.userId = userId;
        this.memberNo = memberNo;
        this.firstName = firstName;
        this.lastName = lastName;
        this.dateOfBirth = dateOfBirth;
        this.address = address;
        this.kycStatus = KycStatus.PENDING;
    }

    public static Member create(Long userId, String memberNo, String firstName, String lastName,
                                LocalDate dateOfBirth, String address) {
        return new Member(userId, memberNo, firstName, lastName, dateOfBirth, address);
    }

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.publicId == null) this.publicId = UUID.randomUUID();
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    // --- behaviour / invariants ---

    private void requirePending(String whatFailed) {
        if (kycStatus != KycStatus.PENDING) {
            throw new ConflictException(whatFailed + " is only allowed while KYC is pending");
        }
    }

    public void updateProfile(String firstName, String lastName, LocalDate dateOfBirth, String address) {
        requirePending("Editing the profile");
        if (firstName != null) this.firstName = firstName;
        if (lastName != null) this.lastName = lastName;
        if (dateOfBirth != null) this.dateOfBirth = dateOfBirth;
        if (address != null) this.address = address;
    }

    public void setBvn(String encrypted, String last4) {
        requirePending("Setting the BVN");
        this.bvnEncrypted = encrypted;
        this.bvnLast4 = last4;
    }

    public void approve(Long reviewerUserId) {
        requirePending("Approval");
        ensureNotSelfReview(reviewerUserId);
        this.kycStatus = KycStatus.APPROVED;
        this.rejectionReason = null;
        this.reviewedBy = reviewerUserId;
        this.reviewedAt = OffsetDateTime.now();
    }

    public void reject(Long reviewerUserId, String reason) {
        requirePending("Rejection");
        ensureNotSelfReview(reviewerUserId);
        this.kycStatus = KycStatus.REJECTED;
        this.rejectionReason = reason;
        this.reviewedBy = reviewerUserId;
        this.reviewedAt = OffsetDateTime.now();
    }

    private void ensureNotSelfReview(Long reviewerUserId) {
        if (reviewerUserId.equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot review your own KYC");
        }
    }

    // --- accessors ---

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public Long getUserId() {
        return userId;
    }

    public String getMemberNo() {
        return memberNo;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public String getAddress() {
        return address;
    }

    public String getBvnLast4() {
        return bvnLast4;
    }

    public KycStatus getKycStatus() {
        return kycStatus;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public Long getReviewedBy() {
        return reviewedBy;
    }

    public OffsetDateTime getReviewedAt() {
        return reviewedAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
