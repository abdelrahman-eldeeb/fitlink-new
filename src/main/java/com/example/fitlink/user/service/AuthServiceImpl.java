package com.example.fitlink.user.service;

import com.example.fitlink.certification.model.CoachCertification;
import com.example.fitlink.certification.repository.CoachCertificationRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.referral.service.ReferralService;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import com.example.fitlink.user.dto.UserDtos;
import com.example.fitlink.user.dto.UserDtos.*;
import com.example.fitlink.user.model.*;
import com.example.fitlink.user.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Period;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository                userRepository;
    private final ClientProfileRepository       clientProfileRepository;
    private final CoachProfileRepository        coachProfileRepository;
    private final CoachCertificationRepository  coachCertificationRepository;
    private final GymRepository                 gymRepository;
    private final SpecialtyRepository           specialtyRepository;
    private final PasswordEncoder               passwordEncoder;
    private final ReferralService                referralService;

    private static final Pattern PHONE_PATTERN =
            Pattern.compile("^01[0125][0-9]{8}$");
    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).{9,}$");

    // ── Client ─────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public UserResponse registerClient(RegisterClientRequest request) {
        validateCommonRegistration(request.email(), request.password(),
                request.phoneNumber(), request.dateOfBirth(), request.gender());

        User user = userRepository.save(User.builder()
                .googleId(request.googleId())
                .passwordHash(passwordEncoder.encode(request.password()))
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .profileImageUrl(request.profileImageUrl())
                .dateOfBirth(request.dateOfBirth())
                .gender(request.gender())
                .role(UserRole.CLIENT)
                .build());

        Set<Specialty> fitnessGoals = request.fitnessGoalSpecialtyIds() == null
                ? new java.util.HashSet<>()
                : new java.util.HashSet<>(specialtyRepository.findAllById(request.fitnessGoalSpecialtyIds()));

        ClientProfile clientProfile = clientProfileRepository.save(ClientProfile.builder()
                .user(user)
                .gender(request.gender())
                .fitnessGoals(fitnessGoals)
                .referralCode(referralService.generateUniqueReferralCode())
                .build());

        referralService.applyReferralOnRegistration(clientProfile, request.referralCode());

        return toUserResponse(user);
    }

    // ── Coach ──────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public UserResponse registerCoach(RegisterCoachRequest request) {
        validateCommonRegistration(request.email(), request.password(),
                request.phoneNumber(), request.dateOfBirth(), request.gender());

        User user = userRepository.save(User.builder()
                .googleId(request.googleId())
                .passwordHash(passwordEncoder.encode(request.password()))
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .profileImageUrl(request.profileImageUrl())
                .dateOfBirth(request.dateOfBirth())
                .gender(request.gender())
                .role(UserRole.COACH)
                .build());

        // Resolve gym affiliation: platform gym takes priority over "other" name.
        Gym affiliatedGym = null;
        if (request.affiliatedGymId() != null) {
            affiliatedGym = gymRepository.findById(request.affiliatedGymId()).orElse(null);
        }
        boolean independent = (affiliatedGym == null)
                && (request.affiliatedGymName() == null
                    || request.affiliatedGymName().isBlank());

        CoachProfile coach = coachProfileRepository.save(CoachProfile.builder()
                .user(user)
                .bio(request.bio())
                .isIndependent(independent)
                .offersOnline(Boolean.TRUE.equals(request.offersOnline()))
                .city(request.city())
                .experienceYears(request.experienceYears())
                .experienceDescription(request.experienceDescription())
                .affiliatedGym(affiliatedGym)
                .affiliatedGymName(
                        affiliatedGym == null ? request.affiliatedGymName() : null)
                .approvalStatus(ApprovalStatus.PENDING)
                .build());

        // Save certification document if uploaded
        if (request.certificationPdf() != null && !request.certificationPdf().isBlank()) {
            coachCertificationRepository.save(CoachCertification.builder()
                    .coach(coach)
                    .title("Registration Certification")
                    .pdfData(request.certificationPdf())
                    .status("PENDING")
                    .build());
        }

        return toUserResponse(user);
    }

    // ── Auth ───────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public UserResponse login(String googleId) {
        return toUserResponse(userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No account found for this Google ID — register first.")));
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse loginWithPassword(String email, String password) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ConflictException("Incorrect email or password."));
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ConflictException("Incorrect email or password.");
        }
        return toUserResponse(user);
    }

    @Override
    @Transactional
    public UserResponse createAdmin(UserDtos.CreateAdminRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new ConflictException("An account with this email already exists.");
        }
        User user = userRepository.save(User.builder()
                .email(request.email())
                .fullName(request.fullName())
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(UserRole.ADMIN)
                .build());
        return toUserResponse(user);
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private void validateCommonRegistration(String email, String password,
                                             String phone, LocalDate dob, String gender) {
        if (userRepository.existsByEmail(email))
            throw new ConflictException("An account with this email already exists.");
        if (password == null || !PASSWORD_PATTERN.matcher(password).matches())
            throw new ConflictException(
                    "Password must be at least 9 characters and include uppercase, " +
                    "lowercase, a number, and a special character.");
        if (phone == null || !PHONE_PATTERN.matcher(phone).matches())
            throw new ConflictException(
                    "Phone must be a valid Egyptian mobile number (e.g. 01012345678).");
        if (userRepository.existsByPhoneNumber(phone))
            throw new ConflictException("This phone number is already registered.");
        if (dob == null || dob.isAfter(LocalDate.now()))
            throw new ConflictException("Date of birth is required and cannot be in the future.");
        if (Period.between(dob, LocalDate.now()).getYears() < 16)
            throw new ConflictException("You must be at least 16 years old to register.");
        if (gender == null || (!gender.equalsIgnoreCase("male") && !gender.equalsIgnoreCase("female")))
            throw new ConflictException("Gender is required.");
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(),
                user.getRole().name(), user.getStatus().name(), user.getDateOfBirth(),
                user.getSuspensionReason(),
                user.getSuspendedUntil() == null ? null : user.getSuspendedUntil().toString(),
                user.getAutoSuspended());
    }
}
