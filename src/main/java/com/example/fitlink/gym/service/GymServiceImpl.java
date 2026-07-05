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
                .managerUserId(manager.getId())
                .businessName(request.businessName())
                .registrationNumber(request.registrationNumber())
                .address(request.address())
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
     * Case-insensitive partial match on business name OR city.
     * Blank search returns all approved gyms.
     */
    @Override
    @Transactional(readOnly = true)
    public List<GymResponse> search(String search) {
        return gymRepository.search(search == null ? "" : search.trim())
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public GymResponse updateGym(Long gymId, UpdateGymRequest request) {
        Gym gym = findGym(gymId);
        if (request.businessName() != null) gym.setBusinessName(request.businessName());
        if (request.address() != null)      gym.setAddress(request.address());
        if (request.city() != null)         gym.setCity(request.city());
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
                gym.getApprovalStatus().name(),
                pendingRejection
        );
    }
}
