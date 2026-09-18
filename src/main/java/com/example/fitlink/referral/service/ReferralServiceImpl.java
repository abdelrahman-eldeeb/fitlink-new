package com.example.fitlink.referral.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.promo.model.DiscountType;
import com.example.fitlink.promo.model.PromoCode;
import com.example.fitlink.promo.model.PromoScope;
import com.example.fitlink.promo.repository.PromoCodeRedemptionRepository;
import com.example.fitlink.promo.repository.PromoCodeRepository;
import com.example.fitlink.referral.dto.ReferralDtos.PersonalPromoCodeResponse;
import com.example.fitlink.referral.dto.ReferralDtos.ReferralSummaryResponse;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;

/** US-47a/US-47b — every client gets a shareable referral code at
 *  registration. Registering with someone else's code credits the referrer
 *  with loyalty points (US-48/49a's shared balance) and gives the new
 *  client a one-time welcome discount promo code. */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class ReferralServiceImpl implements ReferralService {

    private static final int REFERRAL_POINTS_AWARD = 50;
    private static final int WELCOME_DISCOUNT_PERCENT = 15;
    private static final int WELCOME_CODE_VALID_DAYS = 30;
    // Excludes 0/O/1/I so a shared/spoken code isn't ambiguous.
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ClientProfileRepository clientProfileRepository;
    private final PromoCodeRepository promoCodeRepository;
    private final PromoCodeRedemptionRepository promoCodeRedemptionRepository;

    @Override
    public String generateUniqueReferralCode() {
        String code;
        do {
            code = randomCode(7);
        } while (clientProfileRepository.findByReferralCode(code).isPresent());
        return code;
    }

    @Override
    @Transactional
    public void applyReferralOnRegistration(ClientProfile newClient, String referralCodeUsed) {
        if (referralCodeUsed == null || referralCodeUsed.isBlank()) return;

        ClientProfile referrer = clientProfileRepository
                .findByReferralCode(referralCodeUsed.trim().toUpperCase())
                .orElse(null);
        if (referrer == null || referrer.getId().equals(newClient.getId())) return;

        // Atomic, like every other points award — see §0.2a 4. None for a
        // suspended referrer (owner rule 2026-09-18); the newcomer still gets
        // their welcome code below, which is theirs, not the referrer's.
        if (!com.example.fitlink.common.util.SuspensionGate.isSuspended(referrer.getUser())) {
            clientProfileRepository.addToLoyaltyPoints(referrer.getId(), REFERRAL_POINTS_AWARD);
            clientProfileRepository.save(referrer);
        }

        String promoCode;
        do {
            promoCode = "WELCOME" + randomCode(5);
        } while (promoCodeRepository.existsByCodeIgnoreCase(promoCode));

        promoCodeRepository.save(PromoCode.builder()
                .code(promoCode)
                .discountType(DiscountType.PERCENTAGE)
                .discountValue(BigDecimal.valueOf(WELCOME_DISCOUNT_PERCENT))
                .scope(PromoScope.CLIENT)
                .ownerClientProfile(newClient)
                .singleUse(true)
                .expiresAt(LocalDateTime.now().plusDays(WELCOME_CODE_VALID_DAYS))
                .build());
    }

    @Override
    @Transactional(readOnly = true)
    public ReferralSummaryResponse getSummary(Long clientProfileId) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));

        List<PersonalPromoCodeResponse> codes = promoCodeRepository.findByOwnerClientProfileId(clientProfileId)
                .stream()
                .map(p -> new PersonalPromoCodeResponse(
                        p.getId(), p.getCode(), p.getDiscountType().name(), p.getDiscountValue(),
                        p.getExpiresAt(), promoCodeRedemptionRepository.existsByPromoCodeId(p.getId())))
                .toList();

        return new ReferralSummaryResponse(client.getReferralCode(), client.getLoyaltyPoints(), codes);
    }

    private String randomCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}

@RestController
@RequiredArgsConstructor
class ReferralController {

    private final ReferralService referralService;

    @GetMapping("/api/clients/{clientProfileId}/referral-summary")
    public ResponseEntity<ReferralSummaryResponse> getSummary(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(referralService.getSummary(clientProfileId));
    }
}
