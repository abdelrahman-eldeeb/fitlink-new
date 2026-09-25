package com.example.fitlink.schedule.repository;

import com.example.fitlink.schedule.model.ClassRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface ClassRegistrationRepository extends JpaRepository<ClassRegistration, Long>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<ClassRegistration> {

    /**
     * The client's place on this class that is not CANCELLED — REGISTERED,
     * ATTENDED or a FULL attempt. At most one, by
     * {@code uq_class_registrations_schedule_client_live} (phase_ba). A
     * cancelled place is history and is never handed back out: taking the
     * class again is a new row, with its own payment, code and promo use.
     */
    @Query("""
            SELECT r FROM ClassRegistration r
            WHERE r.classSchedule.id = :classScheduleId
              AND r.client.id        = :clientProfileId
              AND r.status <> com.example.fitlink.schedule.model.RegistrationStatus.CANCELLED
            """)
    Optional<ClassRegistration> findLiveByClassScheduleIdAndClientId(
            @Param("classScheduleId") Long classScheduleId,
            @Param("clientProfileId") Long clientProfileId);

    /** Whether this user, as a client, held a place in the class — registered
     *  or attended (ClassScheduleService.requireOpenable). */
    @Query("""
            SELECT COUNT(r) > 0 FROM ClassRegistration r
            WHERE r.classSchedule.id = :classScheduleId
              AND r.client.user.id = :userId
              AND r.status IN (com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED,
                               com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED)
            """)
    boolean userHeldPlace(@Param("classScheduleId") Long classScheduleId, @Param("userId") Long userId);

    /** Which of these classes this user, as a client, has attended — a whole
     *  page of classes in one query (ClassScheduleResponse.attendedByMe). */
    @Query("""
            SELECT DISTINCT r.classSchedule.id FROM ClassRegistration r
            WHERE r.client.user.id = :userId
              AND r.status = com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED
              AND r.classSchedule.id IN :classScheduleIds
            """)
    List<Long> findAttendedClassScheduleIds(@Param("userId") Long userId,
                                            @Param("classScheduleIds") java.util.Collection<Long> classScheduleIds);

    @Query("""
            SELECT r FROM ClassRegistration r
            WHERE r.client.id = :clientProfileId
            ORDER BY r.classSchedule.classDate DESC, r.classSchedule.startTime DESC
            """)
    List<ClassRegistration> findByClientId(@Param("clientProfileId") Long clientProfileId);

    /** Roster for a gym viewing who's registered for one of its classes. */
    @Query("""
            SELECT r FROM ClassRegistration r
            WHERE r.classSchedule.id = :classScheduleId
            ORDER BY r.registeredAt ASC
            """)
    List<ClassRegistration> findByClassScheduleId(@Param("classScheduleId") Long classScheduleId);

    /** US-30a/US-30b — every registration across all of a gym's classes, for
     *  revenue, attendance-rate, and most-popular-class calculations. FitLink
     *  places only: an external attendee is not FitLink business (phase_bq). */
    @Query("SELECT r FROM ClassRegistration r WHERE r.classSchedule.gym.id = :gymId"
            + " AND r.bookingSource = com.example.fitlink.booking.model.BookingSource.FITLINK")
    List<ClassRegistration> findByGymId(@Param("gymId") Long gymId);

    /** A client can't be registered for two overlapping classes, or a class
     *  that overlaps a 1-on-1 session - used from both booking creation and
     *  class registration. */
    @Query("""
            SELECT CASE WHEN COUNT(r) > 0 THEN true ELSE false END
            FROM ClassRegistration r
            WHERE r.client.id             = :clientId
              AND r.status                = 'REGISTERED'
              AND r.classSchedule.classDate = :date
              AND r.classSchedule.startTime < :endTime
              AND r.classSchedule.endTime   > :startTime
            """)
    boolean existsOverlappingForClient(
            @Param("clientId")  Long clientId,
            @Param("date")      LocalDate date,
            @Param("startTime") LocalTime startTime,
            @Param("endTime")   LocalTime endTime);

    /** Cash class registrations awaiting the gym's confirmation of receipt.
     *  Live places only, here and below: a cancelled or no-show place keeps its
     *  PENDING flag, and the auto-confirm sweep used to confirm those too —
     *  recording a payment and crediting the gym for cash that never came. */
    @Query("SELECT r FROM ClassRegistration r WHERE r.classSchedule.gym.id = :gymId "
            + "AND r.paymentConfirmationStatus = 'PENDING' "
            + "AND r.status IN (com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED, com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED) "
            + "ORDER BY r.classSchedule.classDate, r.classSchedule.startTime")
    List<ClassRegistration> findPendingPaymentByGymId(@Param("gymId") Long gymId);

    /** Every cash class place still awaiting a decision, for the auto-confirm sweep. */
    @Query("SELECT r FROM ClassRegistration r WHERE r.paymentConfirmationStatus = 'PENDING' "
            + "AND r.status IN (com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED, com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED)")
    List<ClassRegistration> findAllPendingPayment();

    /** Held to commit by every status change — see BookingRepository.findByIdForUpdate. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ClassRegistration r WHERE r.id = :id")
    Optional<ClassRegistration> findByIdForUpdate(@Param("id") Long id);

    /** A client's own class places: live and completed only. Cancelled and
     *  no-show places are the admin's to see (owner decision 2026-09-24). */
    @Query("""
            SELECT r FROM ClassRegistration r
            WHERE r.client.id = :clientProfileId
              AND r.status IN (com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED,
                               com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED)
            ORDER BY r.classSchedule.classDate DESC, r.classSchedule.startTime DESC
            """)
    List<ClassRegistration> findVisibleByClientId(@Param("clientProfileId") Long clientProfileId);

    /** Live class places a membership covers — ended with it when it is
     *  refunded in full (RefundClosureService). */
    java.util.List<com.example.fitlink.schedule.model.ClassRegistration> findByClientMembership_IdAndStatus(
            Long clientMembershipId, com.example.fitlink.schedule.model.RegistrationStatus status);
}
