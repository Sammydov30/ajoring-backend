package com.ajoring.api.auth;

import com.ajoring.api.auth.dto.UserResponse;
import org.springframework.stereotype.Component;

import java.util.List;

/** Converts a {@link User} entity to its API representation. Entities never leave the service layer. */
@Component
public class UserMapper {

    public UserResponse toResponse(User user) {
        List<String> roles = user.getRoles().stream()
                .map(Role::name)
                .sorted()
                .toList();
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getPhone(),
                user.getStatus().name(),
                roles,
                user.getCreatedAt());
    }
}
