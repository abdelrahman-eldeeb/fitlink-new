package com.example.fitlink.gym.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.gym.dto.GymDtos.RegisterGymRequest;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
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

    @Override
    @Transactional
    public GymResponse registerGym(RegisterGymRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new ConflictException("An account with this email already exists.");
        }

        // Step 1: the manager is just a User with role = GYM_MANAGER -
        // there's no separate "GymManagerProfile" table, since the Gym
        // entity itself holds all the role-specific business details.
        User manager = userRepository.save(User.builder()
                .googleId(request.googleId())
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .role(UserRole.GYM_MANAGER)
                .build());

        // Step 2: the Gym business entity itself, starting PENDING just
        // like a coach (US-10a admin review applies to both).
        Gym gym = gymRepository.save(Gym.builder()
                .manager(manager)
                .businessName(request.businessName())
                .registrationNumber(request.registrationNumber())
                .address(request.address())
                .city(request.city())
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
    @Transactional(readOnly = true)
    public List<GymResponse> searchByCity(String city) {
        // Only APPROVED gyms are ever shown to clients - a gym pending
        // review never appears in search results.
        return gymRepository.findByCityAndApprovalStatus(city, ApprovalStatus.APPROVED).stream()
                .map(this::toResponse)
                .toList();
    }

    private Gym findGym(Long gymId) {
        return gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
    }

    private GymResponse toResponse(Gym gym) {
        return new GymResponse(gym.getId(), gym.getBusinessName(), gym.getCity(), gym.getApprovalStatus().name());
    }
}
