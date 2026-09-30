package com.example.fitlink.common.hero;

import jakarta.validation.Valid;
import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.service.FileStorageService;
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
    private final FileStorageService files;

    /** Always returns all three slots, image null where none has been uploaded,
     *  so the client can render its gradient fallback without guessing which
     *  slots exist. */
    @GetMapping
    @Transactional(readOnly = true)   // the slide's file is lazy; open-in-view is off
    public ResponseEntity<List<HeroSlideResponse>> list() {
        Map<HeroSlot, HeroSlide> stored = heroSlideRepository.findAll().stream()
                .collect(Collectors.toMap(HeroSlide::getSlot, Function.identity()));

        return ResponseEntity.ok(Arrays.stream(HeroSlot.values())
                .map(slot -> new HeroSlideResponse(
                        slot.name(),
                        stored.containsKey(slot) ? imageOf(stored.get(slot)) : null))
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
        // Null or blank clears the slot, as it always has; the edit form's own
        // URL echoed back changes nothing; a data URL is a new picture.
        String incoming = request.image() == null ? "" : request.image();
        if (!files.isUnchanged(slide.getImageFile(), slide.getImage(), incoming)) {
            slide.setImageFile(files.replace(slide.getImageFile(), slide.getImage(),
                    incoming, FilePurpose.HERO_SLIDE, null));
            slide.setImage(null);
        }
        heroSlideRepository.save(slide);
        return ResponseEntity.ok(new HeroSlideResponse(slot.name(), imageOf(slide)));
    }

    private String imageOf(HeroSlide slide) {
        return files.urlOrInline(slide.getImageFile(), slide.getImage());
    }
}
