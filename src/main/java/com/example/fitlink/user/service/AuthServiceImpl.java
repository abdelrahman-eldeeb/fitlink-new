package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.user.dto.UserDtos.RegisterClientRequest;
import com.example.fitlink.user.dto.UserDtos.RegisterCoachRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implements AuthService - the two ways a brand-new account gets created.
 * Both methods write to TWO tables (users + a role profile), which is
 * exactly why they're @Transactional: if the second save() failed, we don't
 * want a User row left behind with no matching profile.
 */
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;

    @Override
    @Transactional
    public UserResponse registerClient(RegisterClientRequest request) {
        assertEmailNotTaken(request.email());

        // Step 1: create the base User row, role = CLIENT.
        User user = userRepository.save(User.builder()
                .googleId(request.googleId())
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .profileImageUrl(request.profileImageUrl())
                .role(UserRole.CLIENT)
                .build());

        // Step 2: create the matching ClientProfile row, linked via the
        // 'user' field above. US-01a: clients need no approval, so there's
        // no status field to set here - they're usable immediately.
        clientProfileRepository.save(ClientProfile.builder()
                .user(user)
                .build());

        return toUserResponse(user);
    }

    @Override
    @Transactional
    public UserResponse registerCoach(RegisterCoachRequest request) {
        assertEmailNotTaken(request.email());

        User user = userRepository.save(User.builder()
                .googleId(request.googleId())
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .profileImageUrl(request.profileImageUrl())
                .role(UserRole.COACH)
                .build());

        // US-01b: unlike clients, coaches land in PENDING and can't take
        // bookings until admin approves them (see AdminApprovalService).
        // request.isIndependent() == null || request.isIndependent() means
        // "default to true (independent) unless the request explicitly said false."
        coachProfileRepository.save(CoachProfile.builder()
                .user(user)
                .bio(request.bio())
                .isIndependent(request.isIndependent() == null || request.isIndependent())
                .offersOnline(Boolean.TRUE.equals(request.offersOnline()))
                .city(request.city())
                .approvalStatus(ApprovalStatus.PENDING)
                .build());

        return toUserResponse(user);
    }

    // Shared guard used by both registration paths - one User per email,
    // regardless of role.
    private void assertEmailNotTaken(String email) {
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("An account with this email already exists.");
        }
    }

    // Converts the entity into the public-facing DTO. This is the boundary
    // where "internal DB shape" becomes "what the API actually returns."
    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole().name(),   // enum -> plain string for JSON
                user.getStatus().name(),
                user.getDateOfBirth()
        );
    }
}
