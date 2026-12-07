package com.ajoring.api.auth.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record UserResponse(
        Long id,
        String email,
        String phone,
        String status,
        List<String> roles,
        OffsetDateTime createdAt
) {
}
