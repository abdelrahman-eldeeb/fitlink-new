package com.example.fitlink.promo.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.util.CancellationWindow;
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
import com.example.fitlink.user.repository.CoachProfileRepository;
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
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;
    private final CoachProfileRepository coachProfileRepository;

    @Override
    @Transactional(readOnly = true)
    public PromoCodeValidationResponse validate(ValidatePromoCodeRequest request) {
        PromoCode promoCode = promoCodeRepository.findByCodeIgnoreCase(request.code()).orElse(null);
        if (promoCode == null) {
            return new PromoCodeValidationResponse(false, null, null, "Promo code not found.", null);
        }

        Rejection rejection = checkEligible(promoCode, request.coachProfileId(), request.gymId(), request.clientProfileId());
        if (rejection != null) {
            return new PromoCodeValidationResponse(false, null, null, rejection.message(), rejection.reason());
        }

        BigDecimal amount = request.amount() != null ? request.amount() : BigDecimal.ZERO;
        BigDecimal discount = computeDiscount(promoCode, amount);
        BigDecimal finalAmount = amount.subtract(discount).max(BigDecimal.ZERO);
        return new PromoCodeValidationResponse(true, discount, finalAmount, "Promo code applied.", null);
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

        Rejection rejection = checkEligible(promoCode, coachProfileId, gymId, clientProfileId);
        if (rejection != null) {
            throw new ConflictException(rejection.message());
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
    @Transactional
    public void clientCancelled(PromoContextType contextType, Long contextId, LocalDateTime scheduledStart) {
        close(contextType, contextId, !CancellationWindow.isWithinPenaltyWindow(scheduledStart));
    }

    @Override
    @Transactional
    public void providerCancelled(PromoContextType contextType, Long contextId) {
        close(contextType, contextId, true);
    }

    @Override
    @Transactional
    public void cancelledUnpaid(PromoContextType contextType, Long contextId) {
        close(contextType, contextId, false);
    }

    /** No lock on the promo code: giving a use back only ever lowers a count,
     *  so a redemption racing it can at worst still see the use as spent —
     *  the same answer it would have had a moment earlier. */
    private void close(PromoContextType contextType, Long contextId, boolean giveUseBack) {
        redemptionRepository.closeOpen(contextType, contextId, giveUseBack, LocalDateTime.now());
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

    /** Why a code was refused. {@code reason} is a stable code for the client
     *  app to translate (null where the app shows the message as it is);
     *  {@code message} is the English text. */
    private record Rejection(String reason, String message) {
        static Rejection of(String message) { return new Rejection(null, message); }
    }

    /** The client has no uses of this code left (phase_ap limit). */
    static final String REASON_PER_CLIENT_LIMIT = "PER_CLIENT_LIMIT";

    /** The code is for other clients (CLIENT or CLIENT_LIST scope). */
    static final String REASON_NOT_FOR_CLIENT = "NOT_FOR_CLIENT";
    /** The code is for a coach this purchase does not pay. */
    static final String REASON_WRONG_COACH = "WRONG_COACH";
    /** The code is for a gym this purchase does not pay. */
    static final String REASON_WRONG_GYM = "WRONG_GYM";

    /**
     * The gym a purchase pays: the one named (a class or membership), else the
     * gym whose books the coach is on (a session or package), whose revenue
     * share that sale carries — the same affiliation PaymentServiceImpl splits
     * on and the one-live-purchase-per-gym rule counts. An independent coach's
     * sale pays no gym. Null = none.
     */
    private Long payingGym(Long coachProfileId, Long gymId) {
        if (gymId != null) return gymId;
        if (coachProfileId == null) return null;
        return coachProfileRepository.findById(coachProfileId)
                .map(c -> c.getAffiliatedGym() != null ? c.getAffiliatedGym().getId() : null)
                .orElse(null);
    }

    /** Null = eligible. */
    private Rejection checkEligible(PromoCode promoCode, Long coachProfileId, Long gymId, Long clientProfileId) {
        Rejection blocked = clientBlocked(clientProfileId);
        if (blocked != null) return blocked;
        if (!Boolean.TRUE.equals(promoCode.getIsActive())) {
            return Rejection.of("This promo code is no longer active.");
        }
        if (promoCode.getExpiresAt() != null && promoCode.getExpiresAt().isBefore(LocalDateTime.now())) {
            return Rejection.of("This promo code has expired.");
        }
        // ── Who the code is for (owner decision 2026-09-18) ──────────────────
        // coachProfileId / gymId name who is being paid, as each checkout
        // passes them: a session or package names its coach, a class or
        // membership its gym. A class never names its coach, so a coach's code
        // does not reach a class they teach — the gym sells and prices it.
        if (promoCode.getScope() == PromoScope.COACH
                && (coachProfileId == null || !promoCode.getCoach().getId().equals(coachProfileId))) {
            return new Rejection(REASON_WRONG_COACH, "This promo code is not valid for this coach.");
        }
        if (promoCode.getScope() == PromoScope.GYM
                && !promoCode.getGym().getId().equals(payingGym(coachProfileId, gymId))) {
            return new Rejection(REASON_WRONG_GYM, "This promo code is not valid for this gym.");
        }
        // US-47b — a personal welcome code only its owner can redeem.
        if (promoCode.getScope() == PromoScope.CLIENT
                && (clientProfileId == null || !promoCode.getOwnerClientProfile().getId().equals(clientProfileId))) {
            return new Rejection(REASON_NOT_FOR_CLIENT, "This promo code is not available to your account.");
        }
        // phase_ay — only the clients the admin listed.
        if (promoCode.getScope() == PromoScope.CLIENT_LIST
                && (clientProfileId == null || !promoCodeRepository.isAllowedClient(promoCode.getId(), clientProfileId))) {
            return new Rejection(REASON_NOT_FOR_CLIENT, "This promo code is not available to your account.");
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
            return Rejection.of("This promo code has already been used.");
        }
        if (promoCode.getMaxRedemptions() != null
                && redemptionRepository.countByPromoCodeId(promoCode.getId())
                   >= promoCode.getMaxRedemptions()) {
            return Rejection.of("This promo code has reached its redemption limit.");
        }
        // Before phase_ap there was no per-client cap at all, so a code that was
        // not single-use could be redeemed by the same client on every booking
        // they ever made. Null still means unlimited, for a code an admin
        // deliberately wants repeatable.
        if (clientProfileId != null && promoCode.getMaxPerClient() != null
                && redemptionRepository.countByPromoCodeIdAndClientId(
                       promoCode.getId(), clientProfileId) >= promoCode.getMaxPerClient()) {
            return new Rejection(REASON_PER_CLIENT_LIMIT, promoCode.getMaxPerClient() == 1
                    ? "You have already used this promo code."
                    : "You have used this promo code the maximum number of times.");
        }
        return null;
    }

    /** A suspended client, or one who owes money (ClientDebtGuard) — owner
     *  rules 2026-09-18. Neither is about the code, so both come first. */
    static final String REASON_CLIENT_SUSPENDED = "CLIENT_SUSPENDED";
    static final String REASON_OUTSTANDING_DEBT = com.example.fitlink.common.exception.OutstandingDebtException.CODE;

    private Rejection clientBlocked(Long clientProfileId) {
        if (clientProfileId == null) return null;
        ClientProfile client = clientProfileRepository.findById(clientProfileId).orElse(null);
        if (client == null) return null;
        if (com.example.fitlink.common.util.SuspensionGate.isSuspended(client.getUser())) {
            return new Rejection(REASON_CLIENT_SUSPENDED, "This account is suspended, so promo codes can't be used.");
        }
        java.math.BigDecimal owed = clientDebtGuard.amountOwed(clientProfileId);
        if (owed.signum() > 0) {
            return new Rejection(REASON_OUTSTANDING_DEBT, new com.example.fitlink.common.exception
                    .OutstandingDebtException(owed).getMessage());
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
                redemptionRepository.sumDiscountByPromoCodeId(promoCode.getId()),
                redemptionRepository.countReturnedByPromoCodeId(promoCode.getId())
        );
    }
}
