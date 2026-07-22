package com.example.fitlink.membership.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.membership.dto.MembershipDtos.CreateMembershipTierRequest;
import com.example.fitlink.membership.dto.MembershipDtos.MembershipTierResponse;
import com.example.fitlink.membership.model.MembershipTier;
import com.example.fitlink.membership.repository.MembershipTierRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MembershipTierServiceImpl implements MembershipTierService {

    private final MembershipTierRepository membershipTierRepository;
    private final GymRepository gymRepository;

    @Override
    @Transactional
    public MembershipTierResponse create(Long gymId, CreateMembershipTierRequest request) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));

        MembershipTier saved = membershipTierRepository.save(MembershipTier.builder()
                .gym(gym)
                .name(request.name())
                .price(request.price())
                .durationDays(request.durationDays())
                .description(request.description())
                .build());

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MembershipTierResponse> listForGym(Long gymId) {
        return membershipTierRepository.findByGymId(gymId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public MembershipTierResponse deactivate(Long membershipTierId) {
        MembershipTier tier = membershipTierRepository.findById(membershipTierId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership tier not found: " + membershipTierId));
        tier.setIsActive(false);
        return toResponse(membershipTierRepository.save(tier));
    }

    private MembershipTierResponse toResponse(MembershipTier t) {
        return new MembershipTierResponse(
                t.getId(),
                t.getGym().getId(),
                t.getName(),
                t.getPrice(),
                t.getDurationDays(),
                t.getDescription(),
                t.getIsActive()
        );
    }
}
