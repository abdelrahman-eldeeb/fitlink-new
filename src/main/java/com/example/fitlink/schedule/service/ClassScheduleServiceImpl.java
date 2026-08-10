package com.example.fitlink.schedule.service;

import com.example.fitlink.booking.service.AvailabilityServiceImpl;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.schedule.dto.ScheduleDtos.*;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.CoachAssignmentStatus;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class ClassScheduleServiceImpl implements ClassScheduleService {

    private final ClassScheduleRepository classScheduleRepository;
    private final GymRepository gymRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final PenaltyService penaltyService;
    private final NotificationService notificationService;
    private final CreditNotifier      creditNotifier;

    @Override
    @Transactional
    public ClassScheduleResponse createClass(Long gymId, CreateClassScheduleRequest request) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));

        // A gym in debt is stopped like anyone else: no new classes on sale
        // until the penalty balance is cleared.
        if (penaltyService.gymHasUnpaidBalance(gymId)) {
            throw new ConflictException(
                    "You have an unpaid penalty balance. Settle it before scheduling classes.");
        }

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
                // US-57d — an assigned coach has to accept before it's confirmed.
                .coachAssignmentStatus(coach != null ? CoachAssignmentStatus.PENDING : null)
                .className(request.className())
                .classDate(request.classDate())
                .startTime(request.startTime())
                .endTime(request.endTime())
                .totalSlots(request.totalSlots())
                .availableSlots(request.totalSlots())
                .priceEgp(request.priceEgp() != null ? request.priceEgp() : BigDecimal.ZERO)
                .build());

        // A coach assigned at creation is told the same way as one assigned
        // later — otherwise a class only shows up in their list silently, and
        // an assignment they have to accept can sit unnoticed.
        if (coach != null) {
            notificationService.notify(coach.getUser().getId(), "New class assigned",
                    "Your gym assigned you \"" + schedule.getClassName() + "\" on "
                            + schedule.getClassDate() + ". Accept or decline it in My Classes.");
        }

        return toResponse(schedule);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> listUpcomingForGym(Long gymId, LocalDate fromDate) {
        // Today's already-finished classes are excluded by the time comparison,
        // so "upcoming" means still to come rather than merely not yesterday.
        LocalTime fromTime = fromDate.isEqual(LocalDate.now()) ? LocalTime.now() : LocalTime.MIN;
        return classScheduleRepository
                .findByGymIdAndClassDateGreaterThanEqualOrderByClassDateAscStartTimeAsc(
                        gymId, fromDate, fromTime)
                .stream().map(this::toResponse).toList();
    }

    /**
     * Assign, reassign or unassign a class's coach after it was created.
     *
     * The assignment goes back to PENDING every time, including a reassignment:
     * a coach who has already accepted can't hand the commitment to someone else
     * on their behalf, and the new coach has to accept for themselves.
     */
    @Override
    @Transactional
    public ClassScheduleResponse assignCoach(Long gymId, Long classScheduleId, Long coachProfileId) {
        ClassSchedule schedule = findSchedule(classScheduleId);
        if (!schedule.getGym().getId().equals(gymId)) {
            throw new ConflictException("This class doesn't belong to this gym.");
        }

        if (coachProfileId == null) {
            schedule.setCoachProfile(null);
            schedule.setCoachAssignmentStatus(null);
            return toResponse(classScheduleRepository.save(schedule));
        }

        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Coach not found: " + coachProfileId));
        if (coach.getAffiliatedGym() == null
                || !coach.getAffiliatedGym().getId().equals(gymId)) {
            throw new ConflictException("You can only assign classes to your own coaches.");
        }

        schedule.setCoachProfile(coach);
        schedule.setCoachAssignmentStatus(CoachAssignmentStatus.PENDING);
        ClassScheduleResponse saved = toResponse(classScheduleRepository.save(schedule));

        notificationService.notify(coach.getUser().getId(), "New class assigned",
                "Your gym assigned you \"" + schedule.getClassName() + "\" on "
                        + schedule.getClassDate() + ". Accept or decline it in My Classes.");
        return saved;
    }

    /** Classes this gym has already run — the counterpart to the upcoming list. */
    @Override
    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> listCompletedForGym(Long gymId) {
        return classScheduleRepository
                .findCompletedForGym(gymId, LocalDate.now(), LocalTime.now())
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> listUpcomingAcrossGyms(LocalDate fromDate, int limit) {
        LocalTime fromTime = fromDate.isEqual(LocalDate.now()) ? LocalTime.now() : LocalTime.MIN;
        return classScheduleRepository.findUpcomingAcrossGyms(fromDate, fromTime)
                .stream().limit(limit).map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ClassScheduleResponse getById(Long classScheduleId) {
        return toResponse(findSchedule(classScheduleId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> listForCoach(Long coachProfileId) {
        return classScheduleRepository.findByCoachProfileId(coachProfileId)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public ClassScheduleResponse acceptAssignment(Long classScheduleId, Long coachProfileId) {
        ClassSchedule schedule = findAssignedTo(classScheduleId, coachProfileId);
        if (schedule.getCoachAssignmentStatus() == CoachAssignmentStatus.ACCEPTED) {
            throw new ConflictException("You have already accepted this class.");
        }
        schedule.setCoachAssignmentStatus(CoachAssignmentStatus.ACCEPTED);
        ClassSchedule saved = classScheduleRepository.save(schedule);

        notificationService.notify(saved.getGym().getManager().getId(), "Class assignment accepted",
                saved.getCoachProfile().getUser().getFullName() + " accepted \""
                        + saved.getClassName() + "\" on " + saved.getClassDate() + ".");
        return toResponse(saved);
    }

    @Override
    @Transactional
    public ClassScheduleResponse rejectAssignment(Long classScheduleId, Long coachProfileId) {
        ClassSchedule schedule = findAssignedTo(classScheduleId, coachProfileId);
        String coachName = schedule.getCoachProfile().getUser().getFullName();

        // Clearing the coach is what drops the class off their list; the class
        // itself stays live so the gym can reassign it rather than lose bookings.
        schedule.setCoachProfile(null);
        schedule.setCoachAssignmentStatus(null);
        ClassSchedule saved = classScheduleRepository.save(schedule);

        notificationService.notify(saved.getGym().getManager().getId(), "Class assignment declined",
                coachName + " declined \"" + saved.getClassName() + "\" on " + saved.getClassDate()
                        + ". The class is now unassigned — assign another coach.");
        return toResponse(saved);
    }

    /** Shared guard: the class exists and is currently assigned to this coach. */
    private ClassSchedule findAssignedTo(Long classScheduleId, Long coachProfileId) {
        ClassSchedule schedule = findSchedule(classScheduleId);
        if (schedule.getCoachProfile() == null
                || !schedule.getCoachProfile().getId().equals(coachProfileId)) {
            throw new ConflictException("This class is not assigned to you.");
        }
        return schedule;
    }

    @Override
    @Transactional
    public ClassScheduleResponse updateTotalSlots(Long classScheduleId, int totalSlots) {
        ClassSchedule schedule = findSchedule(classScheduleId);
        int registeredCount = schedule.getTotalSlots() - schedule.getAvailableSlots();
        if (totalSlots < registeredCount) {
            throw new ConflictException(
                    "Can't set capacity below the " + registeredCount + " client"
                    + (registeredCount == 1 ? "" : "s") + " already registered.");
        }
        int diff = totalSlots - schedule.getTotalSlots();
        schedule.setTotalSlots(totalSlots);
        schedule.setAvailableSlots(Math.max(0, schedule.getAvailableSlots() + diff));
        return toResponse(classScheduleRepository.save(schedule));
    }

    @Override
    @Transactional
    public ClassScheduleResponse deactivate(Long classScheduleId, Long gymId) {
        ClassSchedule schedule = findSchedule(classScheduleId);
        if (!schedule.getGym().getId().equals(gymId)) {
            throw new ConflictException("This class doesn't belong to this gym.");
        }
        if (!Boolean.TRUE.equals(schedule.getIsActive())) {
            throw new ConflictException("This class is already deactivated.");
        }
        // Held to the same notice window as a coach withdrawing a slot: clients
        // get real warning, not a cancellation an hour before they were due to
        // turn up. This is a hard refusal, not a penalty — a gym that pulls a
        // class inside the window has to honour it.
        LocalDateTime classStart = LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime());
        LocalDateTime cutoff = classStart.minusHours(AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS);
        if (!LocalDateTime.now().isBefore(cutoff)) {
            throw new ConflictException(
                    classStart.isBefore(LocalDateTime.now())
                        ? "Cannot deactivate a class that has already started."
                        : "Classes can only be deactivated up to "
                            + AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS
                            + " hours before they start.");
        }

        for (ClassRegistration reg : classRegistrationRepository.findByClassScheduleId(classScheduleId)) {
            if (reg.getStatus() != RegistrationStatus.REGISTERED) continue;
            reg.setStatus(RegistrationStatus.CANCELLED);
            classRegistrationRepository.save(reg);

            if (schedule.getPriceEgp() != null && schedule.getPriceEgp().compareTo(BigDecimal.ZERO) > 0) {
                ClientProfile client = reg.getClient();
                client.setCreditBalance(client.getCreditBalance().add(schedule.getPriceEgp()));
                creditNotifier.credited(client.getUser().getId(), schedule.getPriceEgp(),
                        "\"" + schedule.getClassName() + "\" was cancelled");
                clientProfileRepository.save(client);
            }
            notificationService.notify(reg.getClient().getUser().getId(), "Class cancelled",
                    "\"" + schedule.getClassName() + "\" was cancelled by the gym. "
                            + "You've been refunded in full.");
        }

        schedule.setIsActive(false);
        ClassSchedule saved = classScheduleRepository.save(schedule);

        // No late-deactivation penalty any more: deactivating inside the notice
        // window is refused outright above, so there is no late case left to
        // charge for. PenaltyService.chargeGymForClassDeactivation is retained
        // but no longer called from here.

        return toResponse(saved);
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
                s.getCoachProfile() != null ? s.getCoachProfile().getUser().getFullName() : null,
                s.getIsActive(),
                s.getCoachAssignmentStatus() != null ? s.getCoachAssignmentStatus().name() : null,
                s.getGym() != null ? s.getGym().getBusinessName() : null,
                s.getGym() != null ? s.getGym().getId() : null
        );
    }
}
