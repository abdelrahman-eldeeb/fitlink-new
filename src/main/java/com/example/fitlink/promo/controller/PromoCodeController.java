package com.example.fitlink.promo.controller;

import jakarta.validation.Valid;
import com.example.fitlink.promo.dto.PromoDtos.AudienceOption;
import com.example.fitlink.promo.dto.PromoDtos.CreatePromoCodeRequest;
import com.example.fitlink.promo.dto.PromoDtos.PromoCodeResponse;
import com.example.fitlink.promo.dto.PromoDtos.UpdateMaxPerClientRequest;
import com.example.fitlink.promo.service.PromoCodeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** US-18a — admin promo code CRUD. */
@RestController
@RequestMapping("/api/admin/promo-codes")
@RequiredArgsConstructor
public class PromoCodeController {

    private final PromoCodeService promoCodeService;

    @PostMapping
    public ResponseEntity<PromoCodeResponse> create(@Valid @RequestBody CreatePromoCodeRequest request) {
        return ResponseEntity.ok(promoCodeService.create(request));
    }

    @GetMapping
    public ResponseEntity<List<PromoCodeResponse>> listAll() {
        return ResponseEntity.ok(promoCodeService.listAll());
    }

    @PatchMapping("/{promoCodeId}/toggle")
    public ResponseEntity<PromoCodeResponse> toggleActive(@PathVariable Long promoCodeId) {
        return ResponseEntity.ok(promoCodeService.toggleActive(promoCodeId));
    }

    /** How many times each client may use the code (owner decision 2026-09-18). */
    @PatchMapping("/{promoCodeId}/max-per-client")
    public ResponseEntity<PromoCodeResponse> updateMaxPerClient(
            @PathVariable Long promoCodeId, @Valid @RequestBody UpdateMaxPerClientRequest request) {
        return ResponseEntity.ok(promoCodeService.updateMaxPerClient(promoCodeId, request.maxPerClient(),
                Boolean.TRUE.equals(request.unlimitedPerClient())));
    }

    /** phase_ay — the create form's searchable picker for who a code is for.
     *  type = CLIENT | COACH | GYM; q matches a name or email. */
    @GetMapping("/audience-options")
    public ResponseEntity<List<AudienceOption>> searchAudience(
            @RequestParam String type, @RequestParam(defaultValue = "") String q) {
        return ResponseEntity.ok(promoCodeService.searchAudience(type, q));
    }
}
