package com.example.fitlink.banner.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.banner.dto.BannerDtos.BannerResponse;
import com.example.fitlink.banner.model.BannerAudience;
import com.example.fitlink.banner.model.BannerLanguage;
import com.example.fitlink.banner.service.BannerService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The banners on the caller's own home page. There is no audience parameter:
 * it is the session's role, so each role reads its own banners and only those.
 * {@code lang} is the app's current language: Arabic reads the Arabic banners,
 * anything else the English ones.
 */
@RestController
@RequestMapping("/api/banners")
@RequiredArgsConstructor
public class BannerController {

    private final BannerService bannerService;

    @GetMapping("/home")
    public ResponseEntity<List<BannerResponse>> home(@AuthenticationPrincipal AuthenticatedUser me,
                                                     @RequestParam(required = false) String lang) {
        BannerAudience audience = BannerAudience.of(me.role());
        return ResponseEntity.ok(audience == null ? List.of()
                : bannerService.visibleFor(audience, BannerLanguage.ofTag(lang)));
    }
}
