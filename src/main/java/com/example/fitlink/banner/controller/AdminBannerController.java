package com.example.fitlink.banner.controller;

import com.example.fitlink.banner.dto.BannerDtos.AdminBannerResponse;
import com.example.fitlink.banner.dto.BannerDtos.ReorderBannersRequest;
import com.example.fitlink.banner.dto.BannerDtos.SaveBannerRequest;
import com.example.fitlink.banner.dto.BannerDtos.TargetOption;
import com.example.fitlink.banner.dto.BannerDtos.UpdateBannerStatusRequest;
import com.example.fitlink.banner.service.BannerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Admin → Banners. Admin-only by route (SecurityConfig and RolePolicy both
 *  pin /api/admin/**). */
@RestController
@RequestMapping("/api/admin/banners")
@RequiredArgsConstructor
public class AdminBannerController {

    private final BannerService bannerService;

    /** audience = CLIENT | COACH | GYM, omitted = all three; language = EN | AR,
     *  omitted = both. */
    @GetMapping
    public ResponseEntity<List<AdminBannerResponse>> list(@RequestParam(required = false) String audience,
                                                          @RequestParam(required = false) String language) {
        return ResponseEntity.ok(bannerService.listForAdmin(audience, language));
    }

    @PostMapping
    public ResponseEntity<AdminBannerResponse> create(@Valid @RequestBody SaveBannerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bannerService.create(request));
    }

    @PatchMapping("/{bannerId}")
    public ResponseEntity<AdminBannerResponse> update(@PathVariable Long bannerId,
                                                      @Valid @RequestBody SaveBannerRequest request) {
        return ResponseEntity.ok(bannerService.update(bannerId, request));
    }

    @PatchMapping("/{bannerId}/status")
    public ResponseEntity<AdminBannerResponse> setStatus(@PathVariable Long bannerId,
                                                         @Valid @RequestBody UpdateBannerStatusRequest request) {
        return ResponseEntity.ok(bannerService.setStatus(bannerId, request.status()));
    }

    @PostMapping("/reorder")
    public ResponseEntity<List<AdminBannerResponse>> reorder(@Valid @RequestBody ReorderBannersRequest request) {
        return ResponseEntity.ok(bannerService.reorder(request));
    }

    @DeleteMapping("/{bannerId}")
    public ResponseEntity<Void> delete(@PathVariable Long bannerId) {
        bannerService.delete(bannerId);
        return ResponseEntity.noContent().build();
    }

    /** The searchable picker for COACH_PROFILE / GYM_PROFILE / CLASS_DETAILS. */
    @GetMapping("/targets")
    public ResponseEntity<List<TargetOption>> targets(@RequestParam String destinationType,
                                                      @RequestParam(defaultValue = "") String q) {
        return ResponseEntity.ok(bannerService.searchTargets(destinationType, q));
    }
}
