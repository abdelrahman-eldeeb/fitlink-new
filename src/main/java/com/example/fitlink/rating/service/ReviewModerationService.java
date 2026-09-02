package com.example.fitlink.rating.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.rating.dto.RatingDtos.ModeratedReviewResponse;
import com.example.fitlink.rating.model.CoachRating;
import com.example.fitlink.rating.model.GymRating;
import com.example.fitlink.rating.model.ModerationStatus;
import com.example.fitlink.rating.model.PackageRating;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.rating.repository.PackageRatingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/** US-34 — admin's queue of flagged reviews, spanning all three rating types. */
@Service
@RequiredArgsConstructor
public class ReviewModerationService {

    private final CoachRatingRepository   coachRatingRepository;
    private final GymRatingRepository     gymRatingRepository;
    private final PackageRatingRepository packageRatingRepository;

    @Transactional(readOnly = true)
    public List<ModeratedReviewResponse> listPending() {
        List<ModeratedReviewResponse> all = new java.util.ArrayList<>();
        coachRatingRepository.findPending().forEach(r -> all.add(new ModeratedReviewResponse(
                r.getId(), "COACH", r.getCoach().getUser().getFullName(),
                r.getClient().getUser().getFullName(), r.getStars().intValue(), r.getReviewText(), r.getCreatedAt())));
        gymRatingRepository.findPending().forEach(r -> all.add(new ModeratedReviewResponse(
                r.getId(), "GYM", r.getGym().getBusinessName(),
                r.getClient().getUser().getFullName(), r.getStars().intValue(), r.getReviewText(), r.getCreatedAt())));
        packageRatingRepository.findPending().forEach(r -> all.add(new ModeratedReviewResponse(
                r.getId(), "PACKAGE", r.getCoach().getUser().getFullName(),
                r.getClient().getUser().getFullName(), r.getStars().intValue(), r.getReviewText(), r.getCreatedAt())));
        return all.stream().sorted(Comparator.comparing(ModeratedReviewResponse::createdAt)).toList();
    }

    @Transactional
    public void approve(String reviewType, Long id) {
        setStatus(reviewType, id, ModerationStatus.VISIBLE);
    }

    @Transactional
    public void reject(String reviewType, Long id) {
        setStatus(reviewType, id, ModerationStatus.REJECTED);
    }

    private void setStatus(String reviewType, Long id, ModerationStatus status) {
        switch (reviewType.toUpperCase()) {
            case "COACH" -> {
                CoachRating r = coachRatingRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Review not found: " + id));
                r.setModerationStatus(status);
                coachRatingRepository.save(r);
            }
            case "GYM" -> {
                GymRating r = gymRatingRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Review not found: " + id));
                r.setModerationStatus(status);
                gymRatingRepository.save(r);
            }
            case "PACKAGE" -> {
                PackageRating r = packageRatingRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Review not found: " + id));
                r.setModerationStatus(status);
                packageRatingRepository.save(r);
            }
            default -> throw new BadRequestException("Unknown review type: " + reviewType);
        }
    }
}
