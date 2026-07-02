package com.example.fitlink.schedule.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.schedule.dto.ScheduleDtos.ClassScheduleResponse;
import com.example.fitlink.schedule.dto.ScheduleDtos.CreateClassScheduleRequest;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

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

        if (!request.endTime().isAfter(request.startTime())) {
            throw new ConflictException("Class end time must be after start time.");
        }
        if (request.totalSlots() == null || request.totalSlots() <= 0) {
            throw new ConflictException("totalSlots must be greater than zero.");
        }

        CoachProfile coach = request.coachProfileId() == null ? null
                : coachProfileRepository.findById(request.coachProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Coach profile not found: " + request.coachProfileId()));

        ClassSchedule classSchedule = classScheduleRepository.save(ClassSchedule.builder()
                .gym(gym)
                .coach(coach)
                .className(request.className())
                .classDate(request.classDate())
                .startTime(request.startTime())
                .endTime(request.endTime())
                .totalSlots(request.totalSlots())
                .availableSlots(request.totalSlots())
                .build());

        return toResponse(classSchedule);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> listUpcomingForGym(Long gymId, LocalDate fromDate) {
        LocalDate from = fromDate == null ? LocalDate.now() : fromDate;
        return classScheduleRepository
                .findByGymIdAndClassDateGreaterThanEqualOrderByClassDateAscStartTimeAsc(gymId, from)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    @Override
    @Transactional(readOnly = true)
    public ClassScheduleResponse getById(Long classScheduleId) {
        return toResponse(findClassSchedule(classScheduleId));
    }

    @Override
    @Transactional
    public ClassScheduleResponse updateTotalSlots(Long classScheduleId, int totalSlots) {
        ClassSchedule cs = findClassSchedule(classScheduleId);
        int booked = cs.getTotalSlots() - cs.getAvailableSlots();
        if (totalSlots < booked) {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "Cannot reduce capacity below the number of already-registered clients (" + booked + ").");
        }
        // Adjust available slots by the same delta so booked count stays consistent.
        cs.setAvailableSlots(cs.getAvailableSlots() + (totalSlots - cs.getTotalSlots()));
        cs.setTotalSlots(totalSlots);
        return toResponse(classScheduleRepository.save(cs));
    }

    private ClassSchedule findClassSchedule(Long classScheduleId) {
        return classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
    }

    private ClassScheduleResponse toResponse(ClassSchedule c) {
        return new ClassScheduleResponse(c.getId(), c.getClassName(), c.getClassDate(), c.getStartTime(),
                c.getEndTime(), c.getTotalSlots(), c.getAvailableSlots());
    }
}
