package com.example.fitlink.common.hero;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The sign-up slideshow's artwork.
 *
 * The GET is deliberately unauthenticated-friendly: the slideshow is the first
 * screen a visitor sees, before any account exists.
 */
@RestController
@RequestMapping("/api/hero-slides")
@RequiredArgsConstructor
public class HeroSlideController {

    public record HeroSlideResponse(String slot, String image) {}
    public record UpdateHeroSlideRequest(String image) {}

    private final HeroSlideRepository heroSlideRepository;

    /** Always returns all three slots, image null where none has been uploaded,
     *  so the client can render its gradient fallback without guessing which
     *  slots exist. */
    @GetMapping
    public ResponseEntity<List<HeroSlideResponse>> list() {
        Map<HeroSlot, HeroSlide> stored = heroSlideRepository.findAll().stream()
                .collect(Collectors.toMap(HeroSlide::getSlot, Function.identity()));

        return ResponseEntity.ok(Arrays.stream(HeroSlot.values())
                .map(slot -> new HeroSlideResponse(
                        slot.name(),
                        stored.containsKey(slot) ? stored.get(slot).getImage() : null))
                .toList());
    }

    /** Upsert — the row is created on first upload, so no seed data is needed. */
    @PutMapping("/{slot}")
    @Transactional
    public ResponseEntity<HeroSlideResponse> update(
            @PathVariable HeroSlot slot,
            @Valid @RequestBody UpdateHeroSlideRequest request) {

        HeroSlide slide = heroSlideRepository.findById(slot)
                .orElseGet(() -> HeroSlide.builder().slot(slot).build());
        slide.setImage(request.image());
        heroSlideRepository.save(slide);
        return ResponseEntity.ok(new HeroSlideResponse(slot.name(), slide.getImage()));
    }
}
