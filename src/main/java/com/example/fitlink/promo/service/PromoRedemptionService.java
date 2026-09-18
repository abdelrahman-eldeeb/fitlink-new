package com.example.fitlink.promo.service;

import com.example.fitlink.promo.dto.PromoDtos.PromoCodeValidationResponse;
import com.example.fitlink.promo.dto.PromoDtos.PromoUsageStatsResponse;
import com.example.fitlink.promo.dto.PromoDtos.ValidatePromoCodeRequest;
import com.example.fitlink.promo.model.PromoContextType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface PromoRedemptionService {

    /** Live "Apply" preview — checks active/not-expired/scope-match, does NOT persist. */
    PromoCodeValidationResponse validate(ValidatePromoCodeRequest request);

    /** Re-validates, records the redemption, and returns the discounted amount.
     *  Called at final checkout, never at preview time — a code could expire between
     *  the two, so the discount is never trusted from the preview call. */
    BigDecimal redeem(String code, Long clientProfileId, PromoContextType contextType,
                       Long contextId, Long coachProfileId, Long gymId, BigDecimal originalAmount);

    // ── phase_av: what a cancellation does to the use ─────────────────────
    //
    // Owner decision 2026-09-18. Every cancellation path calls exactly one of
    // these for what it cancelled; each is a no-op when no code was used, and
    // closes the redemption at most once however often it is called.

    /** The client cancelled. The use comes back only outside the late window —
     *  the same {@code CancellationWindow} boundary the client's refund uses —
     *  so a late cancel costs the use as well as half the price. */
    void clientCancelled(PromoContextType contextType, Long contextId, LocalDateTime scheduledStart);

    /** The coach or gym cancelled, or a suspension cancelled for them. Not the
     *  client's doing, so the use always comes back, however late. */
    void providerCancelled(PromoContextType contextType, Long contextId);

    /** Cancelled because the cash never arrived. The client's doing: the use
     *  stays spent, and the row is closed so that a later redemption against
     *  the same (reused) class registration is the only open one. */
    void cancelledUnpaid(PromoContextType contextType, Long contextId);

    PromoUsageStatsResponse getUsageStats(Long promoCodeId);

    List<PromoUsageStatsResponse> getAllUsageStats();
}
