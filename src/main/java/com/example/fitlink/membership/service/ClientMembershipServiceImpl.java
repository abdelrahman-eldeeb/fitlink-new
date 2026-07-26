package com.example.fitlink.membership.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.membership.dto.MembershipDtos.ClientMembershipResponse;
import com.example.fitlink.membership.dto.MembershipDtos.GymMembershipPurchaseResponse;
import com.example.fitlink.membership.dto.MembershipDtos.PurchaseMembershipRequest;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.model.MembershipTier;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.membership.repository.MembershipTierRepository;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ClientMembershipServiceImpl implements ClientMembershipService {

    private final ClientMembershipRepository clientMembershipRepository;
    private final MembershipTierRepository   membershipTierRepository;
    private final ClientProfileRepository    clientProfileRepository;
    private final PromoRedemptionService     promoRedemptionService;

    @Override
    @Transactional
    public ClientMembershipResponse purchase(PurchaseMembershipRequest request) {
        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + request.clientProfileId()));
        MembershipTier tier = membershipTierRepository.findById(request.membershipTierId())
                .orElseThrow(() -> new ResourceNotFoundException("Membership tier not found: " + request.membershipTierId()));

        if (!Boolean.TRUE.equals(tier.getIsActive())) {
            throw new ConflictException("This membership tier is no longer available.");
        }

        LocalDateTime now = LocalDateTime.now();

        // A client can only have one active membership per gym at a time.
        boolean hasActiveMembershipAtGym = clientMembershipRepository
                .findByClientIdAndGymId(client.getId(), tier.getGym().getId()).stream()
                .anyMatch(m -> m.getExpiresAt().isAfter(now));
        if (hasActiveMembershipAtGym) {
            throw new ConflictException("You already have an active membership at this gym.");
        }

        ClientMembership saved = clientMembershipRepository.save(ClientMembership.builder()
                .client(client)
                .membershipTier(tier)
                .gym(tier.getGym())
                .startsAt(now)
                .expiresAt(now.plusDays(tier.getDurationDays()))
                .pricePaid(tier.getPrice())
                .build());

        if (request.promoCode() != null && !request.promoCode().isBlank()) {
            BigDecimal discounted = promoRedemptionService.redeem(request.promoCode(), client.getId(),
                    PromoContextType.MEMBERSHIP, saved.getId(), null, tier.getGym().getId(), tier.getPrice());
            saved.setPricePaid(discounted);
            saved = clientMembershipRepository.save(saved);
        }

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientMembershipResponse> listForClient(Long clientProfileId) {
        return clientMembershipRepository.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<GymMembershipPurchaseResponse> listForGym(Long gymId) {
        return clientMembershipRepository.findByGymId(gymId).stream().map(m -> new GymMembershipPurchaseResponse(
                m.getId(),
                m.getClient().getId(),
                m.getClient().getUser().getFullName(),
                m.getMembershipTier().getId(),
                m.getMembershipTier().getName(),
                m.getStartsAt(),
                m.getExpiresAt(),
                m.getPricePaid(),
                m.getPurchasedAt()
        )).toList();
    }

    private ClientMembershipResponse toResponse(ClientMembership m) {
        return new ClientMembershipResponse(
                m.getId(),
                m.getMembershipTier().getId(),
                m.getMembershipTier().getName(),
                m.getGym().getId(),
                m.getGym().getBusinessName(),
                m.getStartsAt(),
                m.getExpiresAt(),
                m.getPricePaid(),
                m.getPurchasedAt()
        );
    }
}
