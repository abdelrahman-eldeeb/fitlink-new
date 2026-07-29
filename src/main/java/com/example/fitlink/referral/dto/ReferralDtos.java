package com.example.fitlink.referral.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class ReferralDtos {
    private ReferralDtos() {}

    public record ReferralSummaryResponse(
            String referralCode,
            Integer loyaltyPoints,
            List<PersonalPromoCodeResponse> promoCodes
    ) {}

    public record PersonalPromoCodeResponse(
            Long id, String code, String discountType, BigDecimal discountValue,
            LocalDateTime expiresAt, Boolean redeemed
    ) {}
}
