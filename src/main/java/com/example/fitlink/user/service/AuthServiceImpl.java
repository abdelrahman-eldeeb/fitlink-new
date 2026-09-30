package com.example.fitlink.user.service;

import com.example.fitlink.common.geo.GeoPoint;
import com.example.fitlink.common.validation.StoredUrlPolicy;
import com.example.fitlink.common.validation.StoredDocumentPolicy;
import com.example.fitlink.certification.model.CoachCertification;
import com.example.fitlink.certification.repository.CoachCertificationRepository;
import com.example.fitlink.certification.service.NutritionEligibility;
import com.example.fitlink.common.exception.BadRequestException;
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
import com.example.fitlink.user.service.GoogleTokenVerifier.GoogleIdentity;
import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.service.FileStorageService;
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
    private final GoogleAuthService              googleAuthService;
    private final FileStorageService             fileStorageService;

    // ── Client ─────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public UserResponse registerClient(RegisterClientRequest request) {
        // Verified BEFORE anything is written, so a bad token fails the
        // request outright instead of relying on the rollback.
        GoogleIdentity google = verifyGoogleSignup(request.googleIdToken(), request.email());

        registrationValidator.validate(request.email(), request.password(),
                request.phoneNumber(), request.dateOfBirth(), request.gender(),
                google == null);

        User user = userRepository.save(User.builder()
                .googleId(google != null ? google.subject() : null)
                .passwordHash(encodeOrNull(request.password()))
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .profileImageUrl(validatedProfileImage(request.profileImageUrl()))
                .dateOfBirth(request.dateOfBirth())
                .gender(RegistrationValidator.gender(request.gender()))
                .role(UserRole.CLIENT)
                .build());

        Set<Specialty> fitnessGoals = request.fitnessGoalSpecialtyIds() == null
                ? new java.util.HashSet<>()
                : new java.util.HashSet<>(specialtyRepository.findAllById(request.fitnessGoalSpecialtyIds()));

        ClientProfile clientProfile = clientProfileRepository.save(ClientProfile.builder()
                .user(user)
                .gender(RegistrationValidator.gender(request.gender()))
                .fitnessGoals(fitnessGoals)
                .referralCode(referralService.generateUniqueReferralCode())
                .build());

        referralService.applyReferralOnRegistration(clientProfile, request.referralCode());

        linkGoogleIfPresent(user, google);
        return toUserResponse(user);
    }

    // ── Coach ──────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public UserResponse registerCoach(RegisterCoachRequest request) {
        GoogleIdentity google = verifyGoogleSignup(request.googleIdToken(), request.email());

        registrationValidator.validate(request.email(), request.password(),
                request.phoneNumber(), request.dateOfBirth(), request.gender(),
                google == null);
        validateCoachRegistration(request);
        // Checked before anything is written, like the gym's sign-up pin.
        GeoPoint signupLocation = GeoPoint.ofNullable(request.latitude(), request.longitude());

        User user = userRepository.save(User.builder()
                .googleId(google != null ? google.subject() : null)
                .passwordHash(encodeOrNull(request.password()))
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .profileImageUrl(validatedProfileImage(request.profileImageUrl()))
                .dateOfBirth(request.dateOfBirth())
                .gender(RegistrationValidator.gender(request.gender()))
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
                .latitude(signupLocation == null ? null : signupLocation.latitude())
                .longitude(signupLocation == null ? null : signupLocation.longitude())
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

        // Public endpoint. Before this, an anonymous caller could write an
        // unbounded blob of anything into pdf_data, as many times as they liked.
        // Both documents are checked before either is stored, so a bad second
        // file refuses the sign-up without an upload to clean up.
        StoredDocumentPolicy.validate(request.certificationPdf(), "Certification");
        StoredDocumentPolicy.validate(
                request.nutritionCertificationPdf(), "Nutrition certification");

        coachCertificationRepository.save(CoachCertification.builder()
                .coach(coach)
                .title("Registration Certification")
                .documentFile(fileStorageService.store(
                        request.certificationPdf(), FilePurpose.COACH_CERTIFICATE, user.getId()))
                .kind("TRAINING")
                .status("PENDING")
                .build());

        // Optional at signup and reviewed on its own track: a coach who uploads
        // one here is approved as a coach on the training certificate alone, and
        // separately gains diet plans if and when admin clears this one too.
        if (request.nutritionCertificationPdf() != null
                && !request.nutritionCertificationPdf().isBlank()) {
            coachCertificationRepository.save(CoachCertification.builder()
                    .coach(coach)
                    .title("Registration Nutrition Certification")
                    .documentFile(fileStorageService.store(
                            request.nutritionCertificationPdf(), FilePurpose.COACH_CERTIFICATE, user.getId()))
                    .kind(NutritionEligibility.NUTRITION)
                    .status("PENDING")
                    .build());
        }

        linkGoogleIfPresent(user, google);
        return toUserResponse(user);
    }

    // ── Google signup hand-off ────────────────────────────────────────────────

    /**
     * Re-verifies the ID token the signup form carried over from a
     * REGISTRATION_REQUIRED sign-in, and returns null when this is an
     * ordinary password signup.
     *
     * The email check matters: without it a caller could present a valid
     * Google token for their own address while registering the account
     * under a different one, leaving oauth_accounts.email describing an
     * address the account does not use. The signup form is prefilled from
     * the verified profile, so agreeing is the normal case.
     */
    private GoogleIdentity verifyGoogleSignup(String googleIdToken, String email) {
        if (googleIdToken == null || googleIdToken.isBlank()) return null;
        GoogleIdentity identity = googleAuthService.verifyForRegistration(googleIdToken);
        if (email == null || !identity.email().equalsIgnoreCase(email.trim())) {
            throw new ConflictException(
                    "Sign up with the same email address as the Google account you used.");
        }
        return identity;
    }

    /** Writes the oauth_accounts row inside the registration transaction,
     *  so an account and its Google link are never half-created. */
    private void linkGoogleIfPresent(User user, GoogleIdentity google) {
        if (google != null) googleAuthService.linkVerifiedIdentity(user, google);
    }

    /** Null when the account is Google-only — users.password_hash is
     *  nullable precisely so that account can exist without one. */
    private String encodeOrNull(String rawPassword) {
        return (rawPassword == null || rawPassword.isBlank())
                ? null
                : passwordEncoder.encode(rawPassword);
    }

    // ── Auth ───────────────────────────────────────────────────────────────────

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
            throw new BadRequestException("Add at least one place you have trained.");
        if (request.certificationPdf() == null || request.certificationPdf().isBlank())
            throw new BadRequestException("A certification document is required.");
        // Search, recommendations and fitness-goal matching all rank on
        // specialties, so a coach without any is invisible to the very features
        // meant to surface them. Required here rather than left to the profile
        // screen, where it would be optional forever in practice.
        if (request.specialtyIds() == null || request.specialtyIds().isEmpty())
            throw new BadRequestException("Select at least one specialty.");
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

    /** Delegates to the shared mapper so the Google sign-in path and this
     *  one cannot drift apart. Kept as a private method rather than
     *  replaced at every call site, to keep this change small. */
    private UserResponse toUserResponse(User user) {
        return UserResponseMapper.toUserResponse(user);
    }

    /** Both registration paths take an image URL from an anonymous caller. */
    private static String validatedProfileImage(String url) {
        StoredUrlPolicy.validate(url, "Profile image URL");
        return url;
    }
}
