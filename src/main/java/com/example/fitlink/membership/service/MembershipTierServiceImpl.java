package com.example.fitlink.membership.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.util.ApprovalGate;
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
    private final com.example.fitlink.membership.repository.ClientMembershipRepository clientMembershipRepository;
    private final GymRepository gymRepository;

    @Override
    @Transactional
    public MembershipTierResponse create(Long gymId, CreateMembershipTierRequest request) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));

        ApprovalGate.requireApproved(gym, "sell memberships");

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
                .includesClasses(Boolean.TRUE.equals(request.includesClasses()))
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

    /**
     * Deleting is for a tier that was never really used — a typo, a plan that
     * never sold. Once someone has bought it, the purchase is their receipt and
     * their entitlement: it names this tier, and its price and duration are read
     * back off it for as long as the membership runs. Removing the row would
     * strand every one of those, so deactivating stays the way to retire it.
     */
    @Override
    @Transactional
    public void delete(Long membershipTierId) {
        MembershipTier tier = membershipTierRepository.findById(membershipTierId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Membership tier not found: " + membershipTierId));

        long sold = clientMembershipRepository.countByMembershipTierId(membershipTierId);
        if (sold > 0) {
            throw new ConflictException(
                    sold + (sold == 1 ? " client has" : " clients have") + " bought this tier, so it"
                    + " can't be deleted. Deactivate it instead — it stops being sold and their"
                    + " memberships keep running.");
        }
        membershipTierRepository.delete(tier);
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
                t.getIsActive(),
                t.getIncludesClasses()
        );
    }
}
