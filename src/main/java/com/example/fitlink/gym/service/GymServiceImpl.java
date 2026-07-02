package com.example.fitlink.gym.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.gym.dto.GymDtos.RegisterGymRequest;
import com.example.fitlink.gym.dto.GymDtos.UpdateGymRequest;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** US-01c registration (creates a User + Gym together, same two-step
 *  pattern as AuthServiceImpl), plus US-03a city-based discovery. */
@Service
@RequiredArgsConstructor
public class GymServiceImpl implements GymService {

    private final GymRepository gymRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    private static final java.util.regex.Pattern GYM_REG_PATTERN =
            java.util.regex.Pattern.compile("^[A-Za-z0-9/\\-]{3,30}$");
    private static final java.util.regex.Pattern PASSWORD_PATTERN =
            java.util.regex.Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).{9,}$");
    private static final java.util.regex.Pattern PHONE_PATTERN =
            java.util.regex.Pattern.compile("^01[0125][0-9]{8}$");

    @Override
    @Transactional
    public GymResponse registerGym(RegisterGymRequest request) {
        if (userRepository.existsByEmail(request.email()))
            throw new ConflictException("An account with this email already exists.");
        if (request.password() == null || !PASSWORD_PATTERN.matcher(request.password()).matches())
            throw new ConflictException("Password must be 9+ chars with upper, lower, digit and special character.");
        if (request.phoneNumber() == null || !PHONE_PATTERN.matcher(request.phoneNumber()).matches())
            throw new ConflictException("Phone must be a valid Egyptian mobile number (e.g. 01012345678).");
        if (userRepository.existsByPhoneNumber(request.phoneNumber()))
            throw new ConflictException("This phone number is already registered.");
        if (request.registrationNumber() == null || !GYM_REG_PATTERN.matcher(request.registrationNumber()).matches())
            throw new ConflictException("Registration number must match: letters, digits, / or - only, 3-30 chars.");
        if (gymRepository.existsByRegistrationNumber(request.registrationNumber()))
            throw new ConflictException("A gym with this registration number already exists.");
        if (request.dateOfBirth() == null)
            throw new ConflictException("Date of birth is required.");
        int age = java.time.Period.between(request.dateOfBirth(), java.time.LocalDate.now()).getYears();
        if (age < 16) throw new ConflictException("Must be at least 16 years old. Parental guidance required.");

        User manager = userRepository.save(User.builder()
                .googleId(request.googleId())
                .passwordHash(passwordEncoder.encode(request.password()))
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .dateOfBirth(request.dateOfBirth())
                .gender(request.gender())
                .role(UserRole.GYM_MANAGER)
                .build());

        Gym gym = gymRepository.save(Gym.builder()
                .manager(manager)
                .businessName(request.businessName())
                .registrationNumber(request.registrationNumber())
                .buildingNumber(request.buildingNumber())
                .streetName(request.streetName())
                .area(request.area())
                .city(request.city())
                .governorate(request.governorate())
                .googleMapsUrl(request.googleMapsUrl())
                .latitude(request.latitude())
                .longitude(request.longitude())
                .approvalStatus(ApprovalStatus.PENDING)
                .build());

        return toResponse(gym);
    }

    @Override
    @Transactional(readOnly = true)
    public GymResponse getGym(Long gymId) {
        return toResponse(findGym(gymId));
    }

    @Override
    @Transactional
    public GymResponse updateGym(Long gymId, UpdateGymRequest request) {
        Gym gym = findGym(gymId);
        if (request.businessName() != null) gym.setBusinessName(request.businessName());
        if (request.buildingNumber() != null) gym.setBuildingNumber(request.buildingNumber());
        if (request.streetName() != null) gym.setStreetName(request.streetName());
        if (request.area() != null) gym.setArea(request.area());
        if (request.city() != null) gym.setCity(request.city());
        if (request.governorate() != null) gym.setGovernorate(request.governorate());
        if (request.googleMapsUrl() != null) gym.setGoogleMapsUrl(request.googleMapsUrl());
        return toResponse(gymRepository.save(gym));
    }

    @Override
    @Transactional
    public GymResponse acknowledgeRejection(Long gymId) {
        Gym gym = findGym(gymId);
        gym.setRejectionSeen(true);
        return toResponse(gymRepository.save(gym));
    }

    @Override
    @Transactional(readOnly = true)
    public GymResponse getByManagerId(Long managerId) {
        Gym gym = gymRepository.findByManagerId(managerId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found for manager: " + managerId));
        return toResponse(gym);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GymResponse> searchByCity(String city) {
        return gymRepository.findByCityAndApprovalStatus(city, ApprovalStatus.APPROVED).stream()
                .map(this::toResponse)
                .toList();
    }

    private Gym findGym(Long gymId) {
        return gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
    }

    private GymResponse toResponse(Gym gym) {
        String pending = (gym.getApprovalStatus() == ApprovalStatus.REJECTED
                && Boolean.FALSE.equals(gym.getRejectionSeen()))
                ? gym.getRejectionReason() : null;
        return new GymResponse(
                gym.getId(), gym.getBusinessName(), gym.getBuildingNumber(),
                gym.getStreetName(), gym.getArea(), gym.getAddress(),
                gym.getCity(), gym.getGovernorate(), gym.getGoogleMapsUrl(),
                gym.getApprovalStatus().name(), pending
        );
    }
}
