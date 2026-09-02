package com.example.fitlink.promo.controller;

import jakarta.validation.Valid;
import com.example.fitlink.promo.dto.PromoDtos.CreatePromoCodeRequest;
import com.example.fitlink.promo.dto.PromoDtos.PromoCodeResponse;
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
}
