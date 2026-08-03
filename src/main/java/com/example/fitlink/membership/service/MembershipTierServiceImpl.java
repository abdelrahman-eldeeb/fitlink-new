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

        // A membership buys access to the gym, not to one of its coaches — new
        // tiers are always gym-wide. (The entity keeps a coachProfile field for
        // the handful of tiers created while coach-specific tiers existed; see
        // BookingServiceImpl, which still honours it on those.)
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

    /** Deactivating only hides the tier from the buy list — memberships already
     *  sold on it keep running to their expiry date. */
    @Override
    @Transactional
    public MembershipTierResponse deactivate(Long membershipTierId) {
        return setActive(membershipTierId, false);
    }

    /** Puts a deactivated tier back on sale, unchanged. Without this the gym's
     *  only way back was re-creating the tier from scratch. */
    @Override
    @Transactional
    public MembershipTierResponse activate(Long membershipTierId) {
        return setActive(membershipTierId, true);
    }

    private MembershipTierResponse setActive(Long membershipTierId, boolean active) {
        MembershipTier tier = membershipTierRepository.findById(membershipTierId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership tier not found: " + membershipTierId));
        tier.setIsActive(active);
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
