package com.example.fitlink.nutrition.service;

import com.example.fitlink.certification.service.NutritionEligibility;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.nutrition.dto.GroceryDtos.CreateGroceryTemplateRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryTemplateResponse;
import com.example.fitlink.nutrition.model.GroceryTemplate;
import com.example.fitlink.nutrition.repository.GroceryTemplateRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * A coach's library of reusable shopping lists — {@link DietTemplateServiceImpl}
 * again, for the other half of the nutrition service.
 *
 * <p>Applying one is deliberately not an endpoint here, for the same reason it
 * isn't there: the screen loads a template's items into the list editor and
 * {@code CoachGroceryListService.saveList} does the writing, so the rules
 * (certificate still valid, client still holds a diet-plan package, day still
 * free) live on one write path instead of two.
 */
@Service
@RequiredArgsConstructor
public class GroceryTemplateServiceImpl implements GroceryTemplateService {

    private final GroceryTemplateRepository templateRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final NutritionEligibility nutritionEligibility;
    private final GroceryListMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public List<GroceryTemplateResponse> listForCoach(Long coachProfileId) {
        return templateRepository.findByCoachIdOrderByCreatedAtDesc(coachProfileId).stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public GroceryTemplateResponse create(Long coachProfileId, CreateGroceryTemplateRequest request) {
        nutritionEligibility.requireApproved(coachProfileId, "save grocery templates");
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        GroceryTemplate template = GroceryTemplate.builder()
                .coach(coach)
                .name(requireName(request.name()))
                .notes(request.notes())
                .build();
        mapper.replaceItems(template, request.items());
        return mapper.toResponse(templateRepository.save(template));
    }

    @Override
    @Transactional
    public GroceryTemplateResponse update(Long coachProfileId, Long templateId,
                                          CreateGroceryTemplateRequest request) {
        nutritionEligibility.requireApproved(coachProfileId, "edit grocery templates");
        GroceryTemplate template = findOwned(coachProfileId, templateId);

        template.setName(requireName(request.name()));
        template.setNotes(request.notes());
        mapper.replaceItems(template, request.items());
        // Lists written from this template are copies, so they keep whatever
        // the coach sent at the time — editing here never rewrites history.
        return mapper.toResponse(templateRepository.save(template));
    }

    @Override
    @Transactional
    public void delete(Long coachProfileId, Long templateId) {
        templateRepository.delete(findOwned(coachProfileId, templateId));
    }

    private GroceryTemplate findOwned(Long coachProfileId, Long templateId) {
        GroceryTemplate template = templateRepository.findById(templateId)
                .orElseThrow(() -> new ResourceNotFoundException("Template not found: " + templateId));
        if (!template.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This template doesn't belong to you.");
        }
        return template;
    }

    /** Unlike a day, a template has no date to fall back on — an unnamed one is
     *  unpickable from a list of them. */
    private String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new ConflictException("Give this template a name so you can find it later.");
        }
        return name.trim();
    }
}
