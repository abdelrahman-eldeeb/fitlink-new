package com.example.fitlink.promo.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.promo.dto.PromoDtos.PromoCodeValidationResponse;
import com.example.fitlink.promo.dto.PromoDtos.PromoUsageStatsResponse;
import com.example.fitlink.promo.dto.PromoDtos.ValidatePromoCodeRequest;
import com.example.fitlink.promo.model.DiscountType;
import com.example.fitlink.promo.model.PromoCode;
import com.example.fitlink.promo.model.PromoCodeRedemption;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.model.PromoScope;
import com.example.fitlink.promo.repository.PromoCodeRedemptionRepository;
import com.example.fitlink.promo.repository.PromoCodeRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/** US-17/US-18b. */
@Service
@RequiredArgsConstructor
public class PromoRedemptionServiceImpl implements PromoRedemptionService {

    private final PromoCodeRepository promoCodeRepository;
    private final PromoCodeRedemptionRepository redemptionRepository;
    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional(readOnly = true)
    public PromoCodeValidationResponse validate(ValidatePromoCodeRequest request) {
        PromoCode promoCode = promoCodeRepository.findByCodeIgnoreCase(request.code()).orElse(null);
        if (promoCode == null) {
            return new PromoCodeValidationResponse(false, null, null, "Promo code not found.");
        }

        String rejection = checkEligible(promoCode, request.coachProfileId(), request.gymId(), request.clientProfileId());
        if (rejection != null) {
            return new PromoCodeValidationResponse(false, null, null, rejection);
        }

        BigDecimal amount = request.amount() != null ? request.amount() : BigDecimal.ZERO;
        BigDecimal discount = computeDiscount(promoCode, amount);
        BigDecimal finalAmount = amount.subtract(discount).max(BigDecimal.ZERO);
        return new PromoCodeValidationResponse(true, discount, finalAmount, "Promo code applied.");
    }

    @Override
    @Transactional
    public BigDecimal redeem(String code, Long clientProfileId, PromoContextType contextType,
                              Long contextId, Long coachProfileId, Long gymId, BigDecimal originalAmount) {
        PromoCode promoCode = promoCodeRepository.findByCodeIgnoreCase(code)
                .orElseThrow(() -> new ConflictException("Promo code not found."));

        // Re-read the SAME row under a lock before counting anything. Every
        // redemption limit is a count followed by an insert, and unlocked that
        // is a check-then-act two callers both win: both count zero uses of a
        // single-use code, both insert, both get the discount. Locking here and
        // only then calling checkEligible is what makes the counts inside it
        // true for the duration of this transaction.
        //
        // Re-read rather than lock the instance already loaded: a FOR UPDATE on
        // an entity the persistence context is already holding takes the row
        // lock but hands back the cached copy, so the counts would still be
        // read from before the lock. Loading by id inside the lock avoids it.
        promoCode = promoCodeRepository.findByIdForUpdate(promoCode.getId())
                .orElseThrow(() -> new ConflictException("Promo code not found."));

        String rejection = checkEligible(promoCode, coachProfileId, gymId, clientProfileId);
        if (rejection != null) {
            throw new ConflictException(rejection);
        }

        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));

        BigDecimal discount = computeDiscount(promoCode, originalAmount);

        redemptionRepository.save(PromoCodeRedemption.builder()
                .promoCode(promoCode)
                .client(client)
                .contextType(contextType)
                .contextId(contextId)
                .discountAmount(discount)
                .build());

        return originalAmount.subtract(discount).max(BigDecimal.ZERO);
    }

    @Override
    @Transactional(readOnly = true)
    public PromoUsageStatsResponse getUsageStats(Long promoCodeId) {
        PromoCode promoCode = promoCodeRepository.findById(promoCodeId)
                .orElseThrow(() -> new ResourceNotFoundException("Promo code not found: " + promoCodeId));
        return toStats(promoCode);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PromoUsageStatsResponse> getAllUsageStats() {
        return promoCodeRepository.findAllOrderByCreatedAtDesc().stream().map(this::toStats).toList();
    }

    /** Null = eligible; non-null = the rejection message. */
    private String checkEligible(PromoCode promoCode, Long coachProfileId, Long gymId, Long clientProfileId) {
        if (!Boolean.TRUE.equals(promoCode.getIsActive())) {
            return "This promo code is no longer active.";
        }
        if (promoCode.getExpiresAt() != null && promoCode.getExpiresAt().isBefore(LocalDateTime.now())) {
            return "This promo code has expired.";
        }
        if (promoCode.getScope() == PromoScope.COACH
                && (coachProfileId == null || !promoCode.getCoach().getId().equals(coachProfileId))) {
            return "This promo code is not valid for this coach.";
        }
        if (promoCode.getScope() == PromoScope.GYM
                && (gymId == null || !promoCode.getGym().getId().equals(gymId))) {
            return "This promo code is not valid for this gym.";
        }
        // US-47b — a personal welcome code only its owner can redeem.
        if (promoCode.getScope() == PromoScope.CLIENT
                && (clientProfileId == null || !promoCode.getOwnerClientProfile().getId().equals(clientProfileId))) {
            return "This promo code is not valid for your account.";
        }
        // ── Redemption caps ──────────────────────────────────────────────────
        // Correct only while the code row is locked, which redeem() does and
        // validate() deliberately does not: validate is an advisory "would this
        // work?" for the UI, and taking a write lock to answer it would let any
        // client serialise everyone else's redemptions of a popular code. The
        // window that leaves is harmless — validate can say yes and redeem then
        // say no, which is the same thing that happens when someone else
        // redeems the last use a moment later.
        if (Boolean.TRUE.equals(promoCode.getSingleUse())
                && redemptionRepository.existsByPromoCodeId(promoCode.getId())) {
            return "This promo code has already been used.";
        }
        if (promoCode.getMaxRedemptions() != null
                && redemptionRepository.countByPromoCodeId(promoCode.getId())
                   >= promoCode.getMaxRedemptions()) {
            return "This promo code has reached its redemption limit.";
        }
        // Before phase_ap there was no per-client cap at all, so a code that was
        // not single-use could be redeemed by the same client on every booking
        // they ever made. Null still means unlimited, for a code an admin
        // deliberately wants repeatable.
        if (clientProfileId != null && promoCode.getMaxPerClient() != null
                && redemptionRepository.countByPromoCodeIdAndClientId(
                       promoCode.getId(), clientProfileId) >= promoCode.getMaxPerClient()) {
            return promoCode.getMaxPerClient() == 1
                    ? "You have already used this promo code."
                    : "You have used this promo code the maximum number of times.";
        }
        return null;
    }

    private BigDecimal computeDiscount(PromoCode promoCode, BigDecimal amount) {
        BigDecimal raw = promoCode.getDiscountType() == DiscountType.PERCENTAGE
                ? amount.multiply(promoCode.getDiscountValue()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : promoCode.getDiscountValue();
        return raw.min(amount).max(BigDecimal.ZERO);
    }

    private PromoUsageStatsResponse toStats(PromoCode promoCode) {
        return new PromoUsageStatsResponse(
                promoCode.getId(),
                promoCode.getCode(),
                redemptionRepository.countByPromoCodeId(promoCode.getId()),
                redemptionRepository.sumDiscountByPromoCodeId(promoCode.getId())
        );
    }
}
