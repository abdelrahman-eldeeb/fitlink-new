package com.example.fitlink.membership.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.membership.dto.MembershipDtos.CreateMembershipTierRequest;
import com.example.fitlink.membership.dto.MembershipDtos.MembershipTierResponse;
import com.example.fitlink.membership.model.MembershipTier;
import com.example.fitlink.membership.repository.MembershipTierRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MembershipTierServiceImpl implements MembershipTierService {

    private final MembershipTierRepository membershipTierRepository;
    private final GymRepository gymRepository;
    private final CoachProfileRepository coachProfileRepository;

    @Override
    @Transactional
    public MembershipTierResponse create(Long gymId, CreateMembershipTierRequest request) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));

        // A coach-specific tier only makes sense for a coach at this gym, and
        // pins who trains the client for the life of the membership.
        CoachProfile coach = null;
        if (request.coachProfileId() != null) {
            coach = coachProfileRepository.findById(request.coachProfileId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Coach not found: " + request.coachProfileId()));
            if (coach.getAffiliatedGym() == null
                    || !coach.getAffiliatedGym().getId().equals(gymId)) {
                throw new ConflictException("This coach is not affiliated with your gym.");
            }
        }

        MembershipTier saved = membershipTierRepository.save(MembershipTier.builder()
                .gym(gym)
                .coachProfile(coach)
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
                t.getIsActive(),
                t.getCoachProfile() != null ? t.getCoachProfile().getId() : null,
                t.getCoachProfile() != null ? t.getCoachProfile().getUser().getFullName() : null
        );
    }
}
