package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.model.User;

/**
 * The one place a User becomes a UserResponse. Extracted from
 * AuthServiceImpl, which had it private, so the Google sign-in path
 * returns a byte-identical shape to the password path instead of a second
 * hand-written copy that could drift.
 *
 * Note what it does NOT copy: passwordHash, googleId, phone. A response
 * DTO with no field for a secret cannot leak one by accident.
 */
public final class UserResponseMapper {
    private UserResponseMapper() {}

    public static UserResponse toUserResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(),
                user.getRole().name(), user.getStatus().name(), user.getDateOfBirth(),
                user.getSuspensionReason(),
                user.getSuspendedUntil() == null ? null : user.getSuspendedUntil().toString(),
                user.getAutoSuspended());
    }
}
