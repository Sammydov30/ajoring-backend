package com.ajoring.api.auth;

import com.ajoring.api.shared.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only contact lookup, the public face of the auth module for other
 * modules. It lets a module such as {@code member} obtain a user's email and
 * phone to attach to a domain event, without reaching into the {@link User}
 * entity or the user repository directly.
 */
@Service
public class UserDirectory {

    /** A user's contact details. */
    public record UserContact(Long userId, String email, String phone) {
    }

    private final UserRepository users;

    public UserDirectory(UserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public UserContact getContact(Long userId) {
        return users.findById(userId)
                .map(u -> new UserContact(u.getId(), u.getEmail(), u.getPhone()))
                .orElseThrow(() -> new NotFoundException("User not found"));
    }
}
