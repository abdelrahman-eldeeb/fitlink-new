package com.example.fitlink.promo.service;

import com.example.fitlink.promo.dto.PromoDtos.CreatePromoCodeRequest;
import com.example.fitlink.promo.dto.PromoDtos.PromoCodeResponse;

import java.util.List;

public interface PromoCodeService {

    /** US-18a — admin creates a promo code. */
    PromoCodeResponse create(CreatePromoCodeRequest request);

    List<PromoCodeResponse> listAll();

    /** Soft toggle — no hard delete, matches the app's deactivate-only convention. */
    PromoCodeResponse toggleActive(Long promoCodeId);

    /** How many times each client may use the code; at least 1. */
    PromoCodeResponse updateMaxPerClient(Long promoCodeId, int maxPerClient);
}
