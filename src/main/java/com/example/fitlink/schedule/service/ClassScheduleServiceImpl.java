package com.example.fitlink.schedule.service;

import com.example.fitlink.booking.service.AvailabilityServiceImpl;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.payment.service.PaymentService;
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

    /** A full refund. Local because the payment service's own copy is private
     *  and this is the only percentage this class ever asks for. */
    private static final BigDecimal FULL_REFUND = new BigDecimal("100");

    private final ClassScheduleRepository classScheduleRepository;
    private final com.example.fitlink.token.service.ClientRefunds clientRefunds;
    private final GymRepository gymRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final PaymentService paymentService;
    private final ClientProfileRepository clientProfileRepository;
    private final PenaltyService penaltyService;
    private final NotificationService notificationService;
    private final com.example.fitlink.promo.service.PromoRedemptionService promoRedemptionService;
    private final LateCancellationFees lateCancellationFees;
    private final ClassCoachChangeNotifier classCoachChangeNotifier;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public ClassScheduleResponse createClass(Long gymId, CreateClassScheduleRequest request) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));

        ApprovalGate.requireApproved(gym, "schedule classes");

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
            // The rule assignCoach applies, which creation skipped (security
            // audit 2026-10-22, SA-02): naming a coach here put the class on
            // sale under their name and opened its registrants' records to
            // them, for any coach in the system.
            if (coach.getAffiliatedGym() == null || !coach.getAffiliatedGym().getId().equals(gymId)) {
                throw new ConflictException("You can only assign classes to your own coaches.");
            }
            ApprovalGate.requireSellable(coach);
        } else if (Boolean.TRUE.equals(gym.getAutoAssignCoaches())) {
            List<CoachProfile> affiliated = coachProfileRepository.findByAffiliatedGymId(gymId);
            if (!affiliated.isEmpty()) {
                coach = affiliated.get(ThreadLocalRandom.current().nextInt(affiliated.size()));
            }
        } else {
            throw new ConflictException(
                    "Choose a coach — this gym requires manual coach assignment.");
        }
        // A class without a coach two hours before its start is cancelled
        // (owner, 2026-09-24), so one created already inside that window would
        // be cancelled on the next run.
        if (coach == null && insideCoachDeadline(request.classDate().atTime(request.startTime()))) {
            throw new ConflictException("A class starting within "
                    + ClassNoCoachCancellationService.HOURS_BEFORE_START
                    + " hours needs a coach, and this gym has none to assign. Choose a coach.");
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
                            + schedule.getClassDate() + ". Accept or decline it in My Classes.",
                "class.assignedNeedsResponse", java.util.Map.of("class", String.valueOf(schedule.getClassName()), "date", String.valueOf(schedule.getClassDate())));
        }

        return toResponse(schedule);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> listUpcomingForGym(Long gymId, LocalDate fromDate) {
        // Today's already-finished classes are excluded by the time comparison,
        // so "upcoming" means still to come rather than merely not yesterday.
        LocalTime fromTime = fromDate.isEqual(LocalDate.now()) ? LocalTime.now() : LocalTime.MIN;
        // A suspended or unapproved gym's timetable is not found (Discoverability).
        gymRepository.findById(gymId).ifPresent(com.example.fitlink.common.util.Discoverability::requireVisible);
        // A class taken off a suspended coach is listed, marked needsNewCoach
        // (owner decision 2026-09-20).
        return toClientResponses(classScheduleRepository
                .findByGymIdAndClassDateGreaterThanEqualOrderByClassDateAscStartTimeAsc(
                        gymId, fromDate, fromTime));
    }

    /**
     * Assign, reassign or unassign a class's coach after it was created.
     *
     * Assignment takes effect immediately: the class lands in the coach's
     * upcoming list and they are notified. There is no acceptance step — a gym
     * scheduling its own staff is not making an offer, and the coach having to
     * confirm only created a window where a class had a coach on paper who had
     * not agreed to it, which nothing downstream ever checked anyway.
     *
     * A coach who genuinely can't take it raises it with the gym, which
     * reassigns or unassigns here.
     */
    @Override
    @Transactional
    public ClassScheduleResponse assignCoach(Long gymId, Long classScheduleId, Long coachProfileId) {
        // Locked: the no-coach cancellation takes the same lock, so a coach
        // assigned at start − 2h either lands first (the class is kept) or
        // finds it cancelled (phase_bl).
        ClassSchedule schedule = classScheduleRepository.findByIdForUpdate(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        if (!schedule.getGym().getId().equals(gymId)) {
            throw new ConflictException("This class doesn't belong to this gym.");
        }
        if (schedule.getCancelledNoCoachAt() != null) {
            throw new ConflictException("This class was cancelled because it still had no coach "
                    + ClassNoCoachCancellationService.HOURS_BEFORE_START + " hours before it started, "
                    + "so it can't be given a coach.");
        }

        // Whoever has a place or waits for one hears of any change of coach
        // (owner decision 2026-09-19; ClassCoachChangeNotifier).
        CoachProfile previous = schedule.getCoachProfile();
        if (coachProfileId == null) {
            // From two hours before the start a class must have a coach; taking
            // it off now would cancel the class for every client on it.
            LocalDateTime start = schedule.getClassDate().atTime(schedule.getStartTime());
            LocalDateTime end = schedule.getClassDate().atTime(schedule.getEndTime());
            if (insideCoachDeadline(start) && end.isAfter(LocalDateTime.now())) {
                throw new ConflictException("A class needs a coach from "
                        + ClassNoCoachCancellationService.HOURS_BEFORE_START
                        + " hours before it starts, or it is cancelled. Assign another coach instead.");
            }
            schedule.setCoachProfile(null);
            schedule.setCoachAssignmentStatus(null);
            ClassScheduleResponse unassigned = toResponse(classScheduleRepository.save(schedule));
            classCoachChangeNotifier.changed(schedule, previous, null);
            return unassigned;
        }

        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Coach not found: " + coachProfileId));
        if (coach.getAffiliatedGym() == null
                || !coach.getAffiliatedGym().getId().equals(gymId)) {
            throw new ConflictException("You can only assign classes to your own coaches.");
        }
        ApprovalGate.requireSellable(coach);

        schedule.setCoachProfile(coach);
        schedule.setCoachAssignmentStatus(CoachAssignmentStatus.ACCEPTED);
        // A class waiting for a new coach after a suspension has one again,
        // and is back on sale. Unassigning (above) leaves the flag as it was.
        boolean wasWaiting = Boolean.TRUE.equals(schedule.getNeedsNewCoach());
        schedule.setNeedsNewCoach(false);
        ClassScheduleResponse saved = toResponse(classScheduleRepository.save(schedule));
        classCoachChangeNotifier.changed(schedule, previous, coach);
        // Its waitlist was held while it had no coach (WaitlistServiceImpl
        // offers nothing then); with a coach, a free place is offered the
        // ordinary way — to everyone waiting, first to confirm wins.
        if (wasWaiting && schedule.getAvailableSlots() > 0) {
            eventPublisher.publishEvent(new com.example.fitlink.schedule.event.ClassSpotFreedEvent(schedule.getId()));
        }

        notificationService.notify(coach.getUser().getId(), "New class assigned",
                "Your gym assigned you \"" + schedule.getClassName() + "\" on "
                        + schedule.getClassDate() + ". It's in your upcoming classes.",
                "class.assigned", java.util.Map.of("class", String.valueOf(schedule.getClassName()), "date", String.valueOf(schedule.getClassDate())));
        return saved;
    }

    /** Start − 2h has come: from here a class must have a coach. */
    private static boolean insideCoachDeadline(LocalDateTime start) {
        return !LocalDateTime.now().isBefore(start.minusHours(ClassNoCoachCancellationService.HOURS_BEFORE_START));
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
        return toClientResponses(classScheduleRepository.findUpcomingAcrossGyms(fromDate, fromTime)
                .stream().limit(limit).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ClassScheduleResponse getById(Long classScheduleId) {
        ClassSchedule schedule = findSchedule(classScheduleId);
        com.example.fitlink.common.util.Discoverability.requireVisible(schedule.getGym());
        requireOpenable(schedule);
        return toClientResponses(List.of(schedule)).get(0);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> listForCoach(Long coachProfileId) {
        return classScheduleRepository.findByCoachProfileId(coachProfileId)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public ClassScheduleResponse updateTotalSlots(Long classScheduleId, int totalSlots) {
        // Checked here rather than left to the column's CHECK (total_slots > 0),
        // which reached the gym as a 500 "Something went wrong." (gym
        // click-through, 2026-09-16).
        if (totalSlots < 1) {
            throw new BadRequestException("A class needs at least 1 place.");
        }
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

        // Before the places below are cancelled: it counts who is still on.
        lateCancellationFees.onGymCancellation(schedule);

        for (ClassRegistration reg : classRegistrationRepository.findByClassScheduleId(classScheduleId)) {
            if (reg.getStatus() != RegistrationStatus.REGISTERED) continue;
            reg.setStatus(RegistrationStatus.CANCELLED);
            reg.setCancelledAt(java.time.LocalDateTime.now());
            reg.setCancelledBy("GYM");
            classRegistrationRepository.save(reg);
            // An external place closes with the class and that is all: no
            // payment to reverse, no promo, no FitLink account to tell.
            if (reg.isExternal()) continue;
            // The gym cancelled, so any promo use comes back (owner decision 2026-09-18).
            promoRedemptionService.providerCancelled(
                    com.example.fitlink.promo.model.PromoContextType.CLASS, reg.getId());

            // Refund what this place actually cost its holder, not the class's
            // list price. The two part company the moment a promo code, a
            // covering membership or unconfirmed cash is involved, and the list
            // price is the wrong one every time: it credits a client who paid
            // nothing, and it credits more than was ever taken off the gym.
            //
            // Reversing first and crediting the figure it returns is what keeps
            // the two sides equal. The payment service caps the reversal at what
            // each party was actually paid and hands back exactly that sum, so
            // the platform is never left funding the difference.
            BigDecimal refund = paymentService.refundPortionOfClassPayment(reg.getId(), FULL_REFUND);
            if (refund.compareTo(BigDecimal.ZERO) > 0) {
                clientRefunds.classPlace(reg, refund, "\"" + schedule.getClassName() + "\" was cancelled");
            }
            notificationService.notify(reg.getClient().getUser().getId(), "Class cancelled",
                    "\"" + schedule.getClassName() + "\" was cancelled by the gym. "
                            + "Anything you paid for it has been refunded.",
                "class.cancelledByGym", java.util.Map.of("class", String.valueOf(schedule.getClassName())));
        }

        schedule.setIsActive(false);
        ClassSchedule saved = classScheduleRepository.save(schedule);

        // No late-deactivation penalty any more: deactivating inside the notice
        // window is refused outright above, so there is no late case left to
        // charge for. PenaltyService.chargeGymForClassDeactivation is retained
        // but no longer called from here.

        return toResponse(saved);
    }

    /**
     * A class that finished while still waiting for a new coach (owner
     * decision 2026-09-19) is not found for anyone who did not hold a place in
     * it — the gym and admin excepted (Discoverability.mayOpen). Until it
     * finishes it opens for anyone, so a client can join its waitlist.
     */
    @Override
    @Transactional(readOnly = true)
    public void requireOpenable(ClassSchedule schedule) {
        if (!Boolean.TRUE.equals(schedule.getNeedsNewCoach())
                || LocalDateTime.of(schedule.getClassDate(), schedule.getEndTime()).isAfter(LocalDateTime.now())) {
            return;
        }
        if (!com.example.fitlink.common.util.Discoverability.mayOpenFinished(schedule,
                userId -> classRegistrationRepository.userHeldPlace(schedule.getId(), userId))) {
            throw new ResourceNotFoundException("Class schedule not found: " + schedule.getId());
        }
    }

    ClassSchedule findSchedule(Long classScheduleId) {
        return classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class schedule not found: " + classScheduleId));
    }

    private ClassScheduleResponse toResponse(ClassSchedule s) {
        return toResponse(s, false);
    }

    /**
     * The classes a client browses, each saying whether the signed-in client
     * has attended it — one query for the page, and none for anyone who is not
     * a client.
     */
    private List<ClassScheduleResponse> toClientResponses(List<ClassSchedule> schedules) {
        var authentication = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        java.util.Set<Long> attended = java.util.Set.of();
        if (!schedules.isEmpty() && authentication != null
                && authentication.getPrincipal() instanceof com.example.fitlink.auth.model.AuthenticatedUser me
                && me.role() == com.example.fitlink.user.model.UserRole.CLIENT) {
            attended = new java.util.HashSet<>(classRegistrationRepository.findAttendedClassScheduleIds(
                    me.userId(), schedules.stream().map(ClassSchedule::getId).toList()));
        }
        java.util.Set<Long> mine = attended;
        return schedules.stream().map(s -> toResponse(s, mine.contains(s.getId()))).toList();
    }

    private ClassScheduleResponse toResponse(ClassSchedule s, boolean attendedByMe) {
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
                s.getGym() != null ? s.getGym().getId() : null,
                attendedByMe,
                Boolean.TRUE.equals(s.getNeedsNewCoach())
        );
    }
}
