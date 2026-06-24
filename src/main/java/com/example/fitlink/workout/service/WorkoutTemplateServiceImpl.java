package com.example.fitlink.workout.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.workout.dto.WorkoutDtos.ApplyTemplateRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateTemplateRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.ExerciseItem;
import com.example.fitlink.workout.dto.WorkoutDtos.TemplateResponse;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanResponse;
import com.example.fitlink.workout.model.TemplateExercise;
import com.example.fitlink.workout.model.WorkoutTemplate;
import com.example.fitlink.workout.repository.WorkoutTemplateRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
/**
 * US-07b - templates are blueprints with no client attached. The
 * interesting part is applyTemplateToClient(): it doesn't create a
 * WorkoutTemplate copy, it converts the template's exercises into a
 * CreateWorkoutPlanRequest and delegates to WorkoutPlanService - reusing
 * the exact same "deactivate old plan, create new one" logic from there
 * instead of duplicating it.
 */
public class WorkoutTemplateServiceImpl implements WorkoutTemplateService {

    private final WorkoutTemplateRepository workoutTemplateRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final WorkoutPlanService workoutPlanService;

    @Override
    @Transactional
    public TemplateResponse createTemplate(Long coachProfileId, CreateTemplateRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));

        WorkoutTemplate template = WorkoutTemplate.builder()
                .coach(coach)
                .name(request.name())
                .build();

        for (ExerciseItem item : request.exercises()) {
            template.getExercises().add(TemplateExercise.builder()
                    .template(template)
                    .name(item.name())
                    .sets(item.sets())
                    .reps(item.reps())
                    .restSeconds(item.restSeconds())
                    .notes(item.notes())
                    .orderIndex(item.orderIndex())
                    .build());
        }

        return toResponse(workoutTemplateRepository.save(template));
    }

    /** Same issue as WorkoutPlanServiceImpl.getActivePlanForClient() -
     *  toResponse() reads template.getExercises(), a lazy collection. */
    @Override
    @Transactional(readOnly = true)
    public List<TemplateResponse> listForCoach(Long coachProfileId) {
        return workoutTemplateRepository.findByCoachIdOrderByCreatedAtDesc(coachProfileId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public WorkoutPlanResponse applyTemplateToClient(Long coachProfileId, ApplyTemplateRequest request) {
        WorkoutTemplate template = workoutTemplateRepository.findById(request.templateId())
                .orElseThrow(() -> new ResourceNotFoundException("Template not found: " + request.templateId()));

        List<ExerciseItem> items = template.getExercises().stream()
                .map(e -> new ExerciseItem(e.getName(), e.getSets(), e.getReps(), e.getRestSeconds(),
                        e.getNotes(), e.getOrderIndex()))
                .toList();

        CreateWorkoutPlanRequest planRequest = new CreateWorkoutPlanRequest(
                request.clientProfileId(), template.getName(), null, items);

        return workoutPlanService.createPlan(coachProfileId, planRequest);
    }

    private TemplateResponse toResponse(WorkoutTemplate template) {
        List<ExerciseItem> items = template.getExercises().stream()
                .map(e -> new ExerciseItem(e.getName(), e.getSets(), e.getReps(), e.getRestSeconds(),
                        e.getNotes(), e.getOrderIndex()))
                .toList();
        return new TemplateResponse(template.getId(), template.getName(), items);
    }
}
