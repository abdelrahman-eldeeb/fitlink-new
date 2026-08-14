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
import java.util.Set;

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
    private final RegistrationValidator          registrationValidator;
    private final CoachTrainingHistoryWriter     trainingHistoryWriter;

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
        validateCoachRegistration(request);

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
        // Independence is taken from the coach's own answer rather than inferred
        // from an empty gym — validateCoachRegistration has already established
        // that the two agree, so inferring here would only hide a mismatch.
        Gym affiliatedGym = null;
        if (request.affiliatedGymId() != null) {
            affiliatedGym = gymRepository.findById(request.affiliatedGymId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Gym not found: " + request.affiliatedGymId()));
        }

        CoachProfile coach = coachProfileRepository.save(CoachProfile.builder()
                .user(user)
                .bio(request.bio())
                .isIndependent(request.isIndependent())
                .offersOnline(Boolean.TRUE.equals(request.offersOnline()))
                .city(request.city())
                .experienceDescription(request.experienceDescription())
                .affiliatedGym(affiliatedGym)
                .affiliatedGymName(
                        affiliatedGym == null ? request.affiliatedGymName() : null)
                .approvalStatus(ApprovalStatus.PENDING)
                .build());

        // Specialties, validated non-empty above. Resolved by id so an unknown
        // one fails loudly rather than silently registering a coach with fewer
        // specialties than they picked.
        coach.setSpecialties(request.specialtyIds().stream()
                .map(id -> specialtyRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Specialty not found: " + id)))
                .collect(java.util.stream.Collectors.toSet()));

        // Training background, and the experienceYears derived from it. Written
        // after the profile exists because each row points back at the coach.
        trainingHistoryWriter.replace(coach, request.trainingHistory());
        coach.setExperienceYears(trainingHistoryWriter.recomputeExperienceYears(coach.getId()));
        coachProfileRepository.save(coach);

        coachCertificationRepository.save(CoachCertification.builder()
                .coach(coach)
                .title("Registration Certification")
                .pdfData(request.certificationPdf())
                .status("PENDING")
                .build());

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

    // Shared with gym-manager signup in GymServiceImpl — see RegistrationValidator.
    private void validateCommonRegistration(String email, String password,
                                             String phone, LocalDate dob, String gender) {
        registrationValidator.validate(email, password, phone, dob, gender);
    }

    /**
     * Experience, certification and gym affiliation are all mandatory for a
     * coach. Enforced here rather than only in the form because admin approval
     * depends on all three being present — a coach with no certification is not
     * reviewable, and one with no history has nothing for search to rank on.
     */
    private void validateCoachRegistration(RegisterCoachRequest request) {
        if (request.trainingHistory() == null || request.trainingHistory().isEmpty())
            throw new ConflictException("Add at least one place you have trained.");
        if (request.certificationPdf() == null || request.certificationPdf().isBlank())
            throw new ConflictException("A certification document is required.");
        // Search, recommendations and fitness-goal matching all rank on
        // specialties, so a coach without any is invisible to the very features
        // meant to surface them. Required here rather than left to the profile
        // screen, where it would be optional forever in practice.
        if (request.specialtyIds() == null || request.specialtyIds().isEmpty())
            throw new ConflictException("Select at least one specialty.");
        if (request.isIndependent() == null)
            throw new ConflictException("Tell us whether you are affiliated with a gym.");

        boolean namedAGym = request.affiliatedGymId() != null
                || (request.affiliatedGymName() != null && !request.affiliatedGymName().isBlank());
        // "No" plus a gym, or "Yes" with none, means the form and the answer
        // disagree — storing either would leave the profile self-contradictory.
        if (request.isIndependent() && namedAGym)
            throw new ConflictException("You said you are independent but also named a gym.");
        if (!request.isIndependent() && !namedAGym)
            throw new ConflictException("Select your gym, or type its name if it isn't listed.");
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(),
                user.getRole().name(), user.getStatus().name(), user.getDateOfBirth(),
                user.getSuspensionReason(),
                user.getSuspendedUntil() == null ? null : user.getSuspendedUntil().toString(),
                user.getAutoSuspended());
    }
}
