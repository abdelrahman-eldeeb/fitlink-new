package com.example.fitlink.promo.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.promo.dto.PromoDtos.CreatePromoCodeRequest;
import com.example.fitlink.promo.model.PromoCode;
import com.example.fitlink.promo.repository.PromoCodeRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A percentage promo code is at most 100%.
 *
 * <p>Found by the admin click-through, 2026-09-14 (HANDOFF §0.0): create took
 * 150%, and {@code PromoRedemptionServiceImpl.computeDiscount} clamps a discount
 * to the price, so such a code quietly meant "free". A fixed amount above 100 is
 * an ordinary EGP discount and stays allowed.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PromoPercentCapTest {

    @Mock PromoCodeRepository promoCodeRepository;
    @Mock CoachProfileRepository coachProfileRepository;
    @Mock GymRepository gymRepository;
    @Mock com.example.fitlink.user.repository.ClientProfileRepository clientProfileRepository;
    @InjectMocks PromoCodeServiceImpl service;

    private static CreatePromoCodeRequest platformCode(String discountType, String value) {
        return new CreatePromoCodeRequest("ZZCAP", discountType, new BigDecimal(value), "PLATFORM", null, null, null, null, null, null);
    }

    private void storesWhatItIsGiven() {
        when(promoCodeRepository.findByCodeIgnoreCase(any())).thenReturn(Optional.empty());
        when(promoCodeRepository.save(any(PromoCode.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    @DisplayName("over 100% is refused, and nothing is stored")
    void overAHundredPercentRefused() {
        storesWhatItIsGiven();

        assertThatThrownBy(() -> service.create(platformCode("PERCENTAGE", "100.01")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("A percentage discount can be at most 100%.");
        verify(promoCodeRepository, never()).save(any());
    }

    @Test
    @DisplayName("exactly 100% is allowed")
    void aHundredPercentAllowed() {
        storesWhatItIsGiven();

        assertThat(service.create(platformCode("PERCENTAGE", "100")).discountValue())
                .isEqualByComparingTo("100");
    }

    @Test
    @DisplayName("a fixed amount above 100 is an ordinary discount")
    void fixedAmountIsNotCapped() {
        storesWhatItIsGiven();

        assertThat(service.create(platformCode("FIXED_AMOUNT", "150")).discountValue())
                .isEqualByComparingTo("150");
    }
}
