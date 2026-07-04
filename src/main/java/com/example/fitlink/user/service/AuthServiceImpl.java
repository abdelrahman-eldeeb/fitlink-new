package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.certification.model.CoachCertification;
import com.example.fitlink.certification.repository.CoachCertificationRepository;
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
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final CoachCertificationRepository coachCertificationRepository;
    private final PasswordEncoder passwordEncoder;

    // Egyptian mobile number format: starts with 01, then 0/1/2/5, then 8 digits
    private static final Pattern PHONE_PATTERN = Pattern.compile("^01[0125][0-9]{8}$");
    // Password: 8+ chars, 1 upper, 1 lower, 1 digit, 1 special
    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).{9,}$");
    // Gym registration number
    private static final Pattern GYM_REG_PATTERN = Pattern.compile("^[A-Za-z0-9/\\-]{3,30}$");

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

        clientProfileRepository.save(ClientProfile.builder()
                .user(user)
                .gender(request.gender())
                .build());

        return toUserResponse(user);
    }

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

        CoachProfile coach = coachProfileRepository.save(CoachProfile.builder()
                .user(user)
                .bio(request.bio())
                .isIndependent(request.isIndependent() == null || request.isIndependent())
                .offersOnline(Boolean.TRUE.equals(request.offersOnline()))
                .city(request.city())
                .experienceYears(request.experienceYears())
                .experienceDescription(request.experienceDescription())
                .approvalStatus(ApprovalStatus.PENDING)
                .build());

        // If the coach uploaded a certification PDF during registration,
        // save it in the coach_certifications table (not on coach_profiles).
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

    @Override
    @Transactional(readOnly = true)
    public UserResponse login(String googleId) {
        User user = userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No account found for this Google ID - register first."));
        return toUserResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse loginWithPassword(String email, String password) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ConflictException("Incorrect email or password."));
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ConflictException("Incorrect email or password.");
        }
        return toUserResponse(user);
    }

    @Override
    @Transactional
    public UserResponse createAdmin(UserDtos.CreateAdminRequest request) {
        assertEmailNotTaken(request.email());
        assertValidPassword(request.password());
        if (request.phoneNumber() != null && !request.phoneNumber().isBlank()) {
            assertValidPhone(request.phoneNumber());
        }
        // No DOB/gender requirement for admin accounts - they're created
        // by existing admins, not self-registered through the public flow.
        User admin = userRepository.save(User.builder()
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .role(UserRole.ADMIN)
                .build());
        return toUserResponse(admin);
    }

    // -------------------------------------------------------------
    // Shared validation — all three registration paths go through this
    // -------------------------------------------------------------

    private void validateCommonRegistration(String email, String password,
                                             String phone, LocalDate dob, String gender) {
        assertEmailNotTaken(email);
        assertValidPassword(password);
        assertValidPhone(phone);
        assertValidDob(dob);
        assertValidGender(gender);
    }

    private void assertEmailNotTaken(String email) {
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("An account with this email already exists.");
        }
    }

    private void assertValidPassword(String password) {
        if (password == null || !PASSWORD_PATTERN.matcher(password).matches()) {
            throw new ConflictException(
                    "Password must be at least 9 characters and include uppercase, " +
                    "lowercase, a number, and a special character.");
        }
    }

    private void assertValidPhone(String phone) {
        if (phone == null || !PHONE_PATTERN.matcher(phone).matches()) {
            throw new ConflictException(
                    "Phone number must be a valid Egyptian mobile number (e.g. 01012345678).");
        }
        if (userRepository.existsByPhoneNumber(phone)) {
            throw new ConflictException("This phone number is already registered to another account.");
        }
    }

    private void assertValidDob(LocalDate dob) {
        if (dob == null) throw new ConflictException("Date of birth is required.");
        if (dob.isAfter(LocalDate.now())) throw new ConflictException("Date of birth cannot be in the future.");
        int age = Period.between(dob, LocalDate.now()).getYears();
        if (age < 16) throw new ConflictException(
                "You must be at least 16 years old to register. Parental guidance required.");
    }

    private void assertValidGender(String gender) {
        if (gender == null || (!gender.equalsIgnoreCase("male") && !gender.equalsIgnoreCase("female"))) {
            throw new ConflictException("Gender is required and must be 'male' or 'female'.");
        }
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(), user.getEmail(), user.getFullName(),
                user.getRole().name(), user.getStatus().name(), user.getDateOfBirth()
        );
    }
}
