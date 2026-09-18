package com.example.fitlink.promo.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.promo.dto.PromoDtos.CreatePromoCodeRequest;
import com.example.fitlink.promo.dto.PromoDtos.PromoCodeResponse;
import com.example.fitlink.promo.model.DiscountType;
import com.example.fitlink.promo.model.PromoCode;
import com.example.fitlink.promo.model.PromoScope;
import com.example.fitlink.promo.repository.PromoCodeRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PromoCodeServiceImpl implements PromoCodeService {

    /** Redemption clamps a discount to the price, so anything above 100% would
     *  quietly mean "free" rather than fail (HANDOFF §0.0, 2026-09-14). */
    private static final BigDecimal MAX_PERCENT = BigDecimal.valueOf(100);

    private final PromoCodeRepository promoCodeRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;

    @Override
    @Transactional
    public PromoCodeResponse create(CreatePromoCodeRequest request) {
        // Decided by the body alone, so a 400, ahead of any lookup.
        if (DiscountType.PERCENTAGE.name().equals(request.discountType())
                && request.discountValue() != null
                && request.discountValue().compareTo(MAX_PERCENT) > 0) {
            throw new BadRequestException("A percentage discount can be at most 100%.");
        }
        if (promoCodeRepository.findByCodeIgnoreCase(request.code()).isPresent()) {
            throw new ConflictException("A promo code with this code already exists.");
        }

        PromoScope scope = PromoScope.valueOf(request.scope());
        CoachProfile coach = null;
        Gym gym = null;

        switch (scope) {
            case PLATFORM -> {
                if (request.coachProfileId() != null || request.gymId() != null) {
                    throw new ConflictException("A PLATFORM-scoped code cannot target a coach or gym.");
                }
            }
            case COACH -> {
                if (request.coachProfileId() == null || request.gymId() != null) {
                    throw new ConflictException("A COACH-scoped code requires a coachProfileId and no gymId.");
                }
                coach = coachProfileRepository.findById(request.coachProfileId())
                        .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + request.coachProfileId()));
            }
            case GYM -> {
                if (request.gymId() == null || request.coachProfileId() != null) {
                    throw new ConflictException("A GYM-scoped code requires a gymId and no coachProfileId.");
                }
                gym = gymRepository.findById(request.gymId())
                        .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + request.gymId()));
            }
        }

        PromoCode saved = promoCodeRepository.save(PromoCode.builder()
                .code(request.code().toUpperCase())
                .discountType(DiscountType.valueOf(request.discountType()))
                .discountValue(request.discountValue())
                .scope(scope)
                .coach(coach)
                .gym(gym)
                .expiresAt(request.expiresAt())
                // The admin's choice (owner decision 2026-09-18); omitted, the
                // phase_ap default of once per client.
                .maxPerClient(request.maxPerClient() != null ? request.maxPerClient() : 1)
                .build());

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PromoCodeResponse> listAll() {
        return promoCodeRepository.findAllOrderByCreatedAtDesc().stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public PromoCodeResponse toggleActive(Long promoCodeId) {
        PromoCode promoCode = promoCodeRepository.findById(promoCodeId)
                .orElseThrow(() -> new ResourceNotFoundException("Promo code not found: " + promoCodeId));
        promoCode.setIsActive(!promoCode.getIsActive());
        return toResponse(promoCodeRepository.save(promoCode));
    }

    @Override
    @Transactional
    public PromoCodeResponse updateMaxPerClient(Long promoCodeId, int maxPerClient) {
        PromoCode promoCode = promoCodeRepository.findById(promoCodeId)
                .orElseThrow(() -> new ResourceNotFoundException("Promo code not found: " + promoCodeId));
        promoCode.setMaxPerClient(maxPerClient);
        return toResponse(promoCodeRepository.save(promoCode));
    }

    private PromoCodeResponse toResponse(PromoCode p) {
        return new PromoCodeResponse(
                p.getId(),
                p.getCode(),
                p.getDiscountType().name(),
                p.getDiscountValue(),
                p.getScope().name(),
                p.getCoach() != null ? p.getCoach().getId() : null,
                p.getCoach() != null ? p.getCoach().getUser().getFullName() : null,
                p.getGym() != null ? p.getGym().getId() : null,
                p.getGym() != null ? p.getGym().getBusinessName() : null,
                p.getExpiresAt(),
                p.getIsActive(),
                p.getCreatedAt(),
                p.getMaxPerClient()
        );
    }
}
