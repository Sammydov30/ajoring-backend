package com.ajoring.api.member.dto;

import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Partial update: null fields are left unchanged. Allowed only while KYC is pending. */
public record UpdateMemberRequest(
        @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        @Past LocalDate dateOfBirth,
        @Size(max = 255) String address,

        @Pattern(regexp = "^$|^[0-9]{11}$", message = "BVN must be 11 digits")
        String bvn
) {
}
