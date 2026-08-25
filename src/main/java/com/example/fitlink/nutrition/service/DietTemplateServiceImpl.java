package com.example.fitlink.nutrition.service;

import com.example.fitlink.certification.service.NutritionEligibility;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.nutrition.dto.NutritionDtos.CreateDietTemplateRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietTemplateResponse;
import com.example.fitlink.nutrition.model.DietTemplate;
import com.example.fitlink.nutrition.repository.DietTemplateRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * A coach's library of reusable days — the nutrition counterpart to
 * {@link com.example.fitlink.workout.service.WorkoutTemplateServiceImpl}.
 *
 * <p>Applying one is deliberately not an endpoint here. A workout template is
 * applied whole to a booking, but a diet template is a starting point the coach
 * adjusts for the client in front of them — so the screen loads its food into
 * the plan editor and the existing {@code CoachDietPlanService.savePlan} does
 * the writing. That keeps one write path with one set of rules (certificate
 * still valid, client still holds a diet-plan package, day still free) instead
 * of a second one that would have to re-state all of them.
 *
 * <p>Gated on the nutrition certificate like every other write in this domain:
 * a template is nutrition advice sitting in wait, and a coach whose certificate
 * was pulled should not be building more of it.
 */
@Service
@RequiredArgsConstructor
public class DietTemplateServiceImpl implements DietTemplateService {

    private final DietTemplateRepository templateRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final NutritionEligibility nutritionEligibility;
    private final DietPlanMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public List<DietTemplateResponse> listForCoach(Long coachProfileId) {
        return templateRepository.findByCoachIdOrderByCreatedAtDesc(coachProfileId).stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public DietTemplateResponse create(Long coachProfileId, CreateDietTemplateRequest request) {
        nutritionEligibility.requireApproved(coachProfileId, "save diet templates");
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        DietTemplate template = DietTemplate.builder()
                .coach(coach)
                .name(requireName(request.name()))
                .notes(request.notes())
                .build();
        mapper.replaceItems(template, request.foodItems());
        return mapper.toResponse(templateRepository.save(template));
    }

    @Override
    @Transactional
    public DietTemplateResponse update(Long coachProfileId, Long templateId,
                                       CreateDietTemplateRequest request) {
        nutritionEligibility.requireApproved(coachProfileId, "edit diet templates");
        DietTemplate template = findOwned(coachProfileId, templateId);

        template.setName(requireName(request.name()));
        template.setNotes(request.notes());
        mapper.replaceItems(template, request.foodItems());
        // Plans written from this template are copies, so they keep whatever
        // the coach sent at the time — editing here never rewrites history.
        return mapper.toResponse(templateRepository.save(template));
    }

    @Override
    @Transactional
    public void delete(Long coachProfileId, Long templateId) {
        templateRepository.delete(findOwned(coachProfileId, templateId));
    }

    private DietTemplate findOwned(Long coachProfileId, Long templateId) {
        DietTemplate template = templateRepository.findById(templateId)
                .orElseThrow(() -> new ResourceNotFoundException("Template not found: " + templateId));
        if (!template.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This template doesn't belong to you.");
        }
        return template;
    }

    /** Unlike a day, a template has no date to fall back on — an unnamed one
     *  is unpickable from a list of them. */
    private String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new ConflictException("Give this template a name so you can find it later.");
        }
        return name.trim();
    }
}
