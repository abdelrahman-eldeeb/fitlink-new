package com.example.fitlink.schedule.repository;

import com.example.fitlink.schedule.model.ClassSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface ClassScheduleRepository extends JpaRepository<ClassSchedule, Long> {

    /** Classes this coach's suspension took off them (phase_bm), whatever
     *  has happened to them since; the reinstatement decides. */
    List<ClassSchedule> findByUnassignedSuspendedCoachId(Long coachProfileId);

    /**
     * Upcoming classes for one gym.
     *
     * The time comparison matters: classDate >= today alone kept a class that
     * finished this morning in an "upcoming" list all day. A class is upcoming
     * until it has actually ended.
     */
    @Query("""
            SELECT cs FROM ClassSchedule cs
            WHERE cs.gym.id = :gymId
              AND (cs.classDate > :fromDate
                   OR (cs.classDate = :fromDate AND cs.endTime > :fromTime))
            ORDER BY cs.classDate ASC, cs.startTime ASC
            """)
    List<ClassSchedule> findByGymIdAndClassDateGreaterThanEqualOrderByClassDateAscStartTimeAsc(
            @Param("gymId") Long gymId,
            @Param("fromDate") LocalDate fromDate,
            @Param("fromTime") LocalTime fromTime);

    /** Classes this gym has already run, most recent first. */
    @Query("""
            SELECT cs FROM ClassSchedule cs
            WHERE cs.gym.id = :gymId
              AND (cs.classDate < :fromDate
                   OR (cs.classDate = :fromDate AND cs.endTime <= :fromTime))
            ORDER BY cs.classDate DESC, cs.startTime DESC
            """)
    List<ClassSchedule> findCompletedForGym(
            @Param("gymId") Long gymId,
            @Param("fromDate") LocalDate fromDate,
            @Param("fromTime") LocalTime fromTime);

    /**
     * Upcoming classes across every gym, for the client's browse rail.
     *
     * Deactivated classes are excluded here rather than filtered afterwards: a
     * cancelled class is not something to advertise, and paging a list that is
     * later thinned client-side gives the wrong count. So are an unapproved
     * or suspended gym's (Discoverability). A class taken off a suspended
     * coach is listed, marked needsNewCoach (owner decision 2026-09-20).
     */
    @Query("""
            SELECT cs FROM ClassSchedule cs
            WHERE (cs.classDate > :fromDate
                   OR (cs.classDate = :fromDate AND cs.endTime > :fromTime))
              AND cs.isActive = true
              AND cs.gym.approvalStatus = 'APPROVED'
              AND cs.gym.manager.status <> 'SUSPENDED'
            ORDER BY cs.classDate ASC, cs.startTime ASC
            """)
    List<ClassSchedule> findUpcomingAcrossGyms(@Param("fromDate") LocalDate fromDate,
                                               @Param("fromTime") LocalTime fromTime);

    /** US-57d — every class currently assigned to this coach, newest first.
     *  Rejected assignments are absent because rejecting clears the coach. */
    @Query("""
            SELECT cs FROM ClassSchedule cs
            WHERE cs.coachProfile.id = :coachProfileId
            ORDER BY cs.classDate DESC, cs.startTime DESC
            """)
    List<ClassSchedule> findByCoachProfileId(@Param("coachProfileId") Long coachProfileId);

    /** The class row, locked: the no-coach cancellation and a gym assigning a
     *  coach decide on it one at a time (phase_bl). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cs FROM ClassSchedule cs WHERE cs.id = :id")
    java.util.Optional<ClassSchedule> findByIdForUpdate(@Param("id") Long id);

    /**
     * Classes with no coach — never given one, or waiting for a new one after
     * a suspension (owner, 2026-09-24: any class) — whose start is at or
     * before {@code cutoff} (start − 2h has come) and that have not ended by
     * {@code now}: what ClassNoCoachCancellationScheduler cancels. A class
     * that already ended is history and is left alone.
     */
    @Query("""
            SELECT cs.id FROM ClassSchedule cs
            WHERE (cs.needsNewCoach = true OR cs.coachProfile IS NULL)
              AND cs.isActive = true
              AND cs.cancelledNoCoachAt IS NULL
              AND (cs.classDate < :cutoffDate
                   OR (cs.classDate = :cutoffDate AND cs.startTime <= :cutoffTime))
              AND (cs.classDate > :nowDate
                   OR (cs.classDate = :nowDate AND cs.endTime > :nowTime))
            ORDER BY cs.classDate ASC, cs.startTime ASC
            """)
    List<Long> findIdsStillWithoutCoachStartingBy(@Param("cutoffDate") LocalDate cutoffDate,
                                                  @Param("cutoffTime") LocalTime cutoffTime,
                                                  @Param("nowDate") LocalDate nowDate,
                                                  @Param("nowTime") LocalTime nowTime);

    /** Every class the job cancelled for having no coach, latest first. */
    @Query("""
            SELECT cs FROM ClassSchedule cs JOIN FETCH cs.gym
            WHERE cs.cancelledNoCoachAt IS NOT NULL
            ORDER BY cs.cancelledNoCoachAt DESC
            """)
    List<ClassSchedule> findCancelledForNoCoach();

    /** A coach's classes that have not started yet, soonest first — what a
     *  suspension takes off them. */
    @Query("""
            SELECT cs FROM ClassSchedule cs
            WHERE cs.coachProfile.id = :coachProfileId
              AND (cs.classDate > :fromDate
                   OR (cs.classDate = :fromDate AND cs.startTime > :fromTime))
            ORDER BY cs.classDate ASC, cs.startTime ASC
            """)
    List<ClassSchedule> findNotStartedForCoach(@Param("coachProfileId") Long coachProfileId,
                                               @Param("fromDate") LocalDate fromDate,
                                               @Param("fromTime") LocalTime fromTime);
}
