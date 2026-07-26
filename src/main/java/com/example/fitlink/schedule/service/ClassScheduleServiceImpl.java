package com.example.fitlink.schedule.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.schedule.dto.ScheduleDtos.*;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class ClassScheduleServiceImpl implements ClassScheduleService {

    private final ClassScheduleRepository classScheduleRepository;
    private final GymRepository gymRepository;
    private final CoachProfileRepository coachProfileRepository;

    @Override
    @Transactional
    public ClassScheduleResponse createClass(Long gymId, CreateClassScheduleRequest request) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));

        CoachProfile coach = null;
        if (request.coachProfileId() != null) {
            coach = coachProfileRepository.findById(request.coachProfileId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Coach not found: " + request.coachProfileId()));
        } else if (Boolean.TRUE.equals(gym.getAutoAssignCoaches())) {
            List<CoachProfile> affiliated = coachProfileRepository.findByAffiliatedGymId(gymId);
            if (!affiliated.isEmpty()) {
                coach = affiliated.get(ThreadLocalRandom.current().nextInt(affiliated.size()));
            }
        } else {
            throw new ConflictException(
                    "Choose a coach — this gym requires manual coach assignment.");
        }

        ClassSchedule schedule = classScheduleRepository.save(ClassSchedule.builder()
                .gym(gym)
                .coachProfile(coach)
                .className(request.className())
                .classDate(request.classDate())
                .startTime(request.startTime())
                .endTime(request.endTime())
                .totalSlots(request.totalSlots())
                .availableSlots(request.totalSlots())
                .priceEgp(request.priceEgp() != null ? request.priceEgp() : BigDecimal.ZERO)
                .build());

        return toResponse(schedule);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> listUpcomingForGym(Long gymId, LocalDate fromDate) {
        return classScheduleRepository
                .findByGymIdAndClassDateGreaterThanEqualOrderByClassDateAscStartTimeAsc(gymId, fromDate)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ClassScheduleResponse getById(Long classScheduleId) {
        return toResponse(findSchedule(classScheduleId));
    }

    @Override
    @Transactional
    public ClassScheduleResponse updateTotalSlots(Long classScheduleId, int totalSlots) {
        ClassSchedule schedule = findSchedule(classScheduleId);
        int diff = totalSlots - schedule.getTotalSlots();
        schedule.setTotalSlots(totalSlots);
        schedule.setAvailableSlots(Math.max(0, schedule.getAvailableSlots() + diff));
        return toResponse(classScheduleRepository.save(schedule));
    }

    ClassSchedule findSchedule(Long classScheduleId) {
        return classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class schedule not found: " + classScheduleId));
    }

    private ClassScheduleResponse toResponse(ClassSchedule s) {
        return new ClassScheduleResponse(
                s.getId(),
                s.getClassName(),
                s.getClassDate(),
                s.getStartTime(),
                s.getEndTime(),
                s.getTotalSlots(),
                s.getAvailableSlots(),
                s.getPriceEgp() != null ? s.getPriceEgp() : BigDecimal.ZERO,
                s.getCoachProfile() != null ? s.getCoachProfile().getId() : null,
                s.getCoachProfile() != null ? s.getCoachProfile().getUser().getFullName() : null
        );
    }
}
