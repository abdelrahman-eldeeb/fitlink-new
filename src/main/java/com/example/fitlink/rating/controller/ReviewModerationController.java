package com.example.fitlink.rating.controller;

import com.example.fitlink.rating.dto.RatingDtos.ModeratedReviewResponse;
import com.example.fitlink.rating.service.ReviewModerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** US-34 — admin's flagged-review queue. */
@RestController
@RequestMapping("/api/admin/reviews")
@RequiredArgsConstructor
public class ReviewModerationController {

    private final ReviewModerationService reviewModerationService;

    @GetMapping("/pending")
    public ResponseEntity<List<ModeratedReviewResponse>> listPending() {
        return ResponseEntity.ok(reviewModerationService.listPending());
    }

    @PatchMapping("/{reviewType}/{id}/approve")
    public ResponseEntity<Void> approve(@PathVariable String reviewType, @PathVariable Long id) {
        reviewModerationService.approve(reviewType, id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{reviewType}/{id}/reject")
    public ResponseEntity<Void> reject(@PathVariable String reviewType, @PathVariable Long id) {
        reviewModerationService.reject(reviewType, id);
        return ResponseEntity.noContent().build();
    }
}
