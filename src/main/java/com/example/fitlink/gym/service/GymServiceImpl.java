package com.example.fitlink.gym.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.dto.GymDtos.*;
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

@Service
@RequiredArgsConstructor
public class GymServiceImpl implements GymService {

    private final GymRepository gymRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public GymResponse registerGym(RegisterGymRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new ConflictException("An account with this email already exists.");
        }
        if (request.password() == null || request.password().length() < 8) {
            throw new ConflictException("Password must be at least 8 characters.");
        }

        User manager = userRepository.save(User.builder()
                .googleId(request.googleId())
                .passwordHash(passwordEncoder.encode(request.password()))
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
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
                .latitude(request.latitude())
                .longitude(request.longitude())
                .googleMapsUrl(request.googleMapsUrl())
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
    @Transactional(readOnly = true)
    public GymResponse getByManagerUserId(Long userId) {
        return toResponse(gymRepository.findByManagerId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No gym found for manager user: " + userId)));
    }

    /**
     * Prefix match on business name; city and classTypeId are independent
     * Refine filters (AND), not folded into the free-text search (OR).
     * Blank search returns all approved gyms.
     */
    @Override
    @Transactional(readOnly = true)
    public List<GymResponse> search(String search, String city, Long classTypeId) {
        String trimmed = search == null ? "" : search.trim();
        String namePattern = "%" + trimmed.toLowerCase() + "%";
        String trimmedCity = city == null ? "" : city.trim();
        String cityPattern = trimmedCity.isEmpty() ? null : "%" + trimmedCity.toLowerCase() + "%";
        return gymRepository.search(trimmed, namePattern, cityPattern, classTypeId)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public GymResponse updateGym(Long gymId, UpdateGymRequest request) {
        Gym gym = findGym(gymId);
        if (request.businessName() != null)   gym.setBusinessName(request.businessName());
        if (request.buildingNumber() != null) gym.setBuildingNumber(request.buildingNumber());
        if (request.streetName() != null)     gym.setStreetName(request.streetName());
        if (request.area() != null)           gym.setArea(request.area());
        if (request.city() != null)           gym.setCity(request.city());
        if (request.governorate() != null)    gym.setGovernorate(request.governorate());
        if (request.googleMapsUrl() != null)  gym.setGoogleMapsUrl(request.googleMapsUrl());
        if (request.bio() != null)            gym.setBio(request.bio());
        if (request.coverImage() != null)     gym.setCoverImage(request.coverImage());
        if (request.autoAssignCoaches() != null) gym.setAutoAssignCoaches(request.autoAssignCoaches());
        return toResponse(gymRepository.save(gym));
    }

    @Override
    @Transactional
    public GymResponse acknowledgeRejection(Long gymId) {
        Gym gym = findGym(gymId);
        gym.setRejectionSeen(true);
        return toResponse(gymRepository.save(gym));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private Gym findGym(Long gymId) {
        return gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
    }

    private GymResponse toResponse(Gym gym) {
        String pendingRejection = (gym.getApprovalStatus() == ApprovalStatus.REJECTED
                && Boolean.FALSE.equals(gym.getRejectionSeen()))
                ? gym.getRejectionReason() : null;

        return new GymResponse(
                gym.getId(),
                gym.getBusinessName(),
                gym.getBuildingNumber(),
                gym.getStreetName(),
                gym.getArea(),
                gym.getAddress(),
                gym.getCity(),
                gym.getGovernorate(),
                gym.getGoogleMapsUrl(),
                gym.getBio(),
                gym.getCoverImage(),
                gym.getApprovalStatus().name(),
                pendingRejection,
                gym.getAverageRating(),
                gym.getRatingCount(),
                gym.getAutoAssignCoaches()
        );
    }
}
