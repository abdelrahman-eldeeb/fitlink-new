package com.example.fitlink.promo.service;

import com.example.fitlink.promo.dto.PromoDtos.AudienceOption;
import com.example.fitlink.promo.dto.PromoDtos.CreatePromoCodeRequest;
import com.example.fitlink.promo.dto.PromoDtos.PromoCodeResponse;

import java.util.List;

public interface PromoCodeService {

    /** US-18a — admin creates a promo code. */
    PromoCodeResponse create(CreatePromoCodeRequest request);

    List<PromoCodeResponse> listAll();

    /** Soft toggle — no hard delete, matches the app's deactivate-only convention. */
    PromoCodeResponse toggleActive(Long promoCodeId);

    /** How many times each client may use the code: at least 1, or no limit
     *  ({@code unlimited} with a null number). Exactly one of the two. */
    PromoCodeResponse updateMaxPerClient(Long promoCodeId, Integer maxPerClient, boolean unlimited);

    /** phase_ay — the admin's picker: up to 20 clients, coaches or gyms
     *  ({@code type}) whose name or email contains {@code query}. */
    List<AudienceOption> searchAudience(String type, String query);
}
