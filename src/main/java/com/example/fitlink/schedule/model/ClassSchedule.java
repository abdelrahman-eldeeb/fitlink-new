package com.example.fitlink.schedule.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.sessiontype.model.SessionType;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "class_schedules")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClassSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coachProfile;

    /** US-57d — PENDING until the assigned coach accepts. Always null when
     *  coachProfile is null, since a rejection clears both. */
    @Enumerated(EnumType.STRING)
    @Column(name = "coach_assignment_status", length = 10)
    private CoachAssignmentStatus coachAssignmentStatus;

    @Column(name = "class_name", nullable = false, length = 150)
    private String className;

    @Column(name = "class_date", nullable = false)
    private LocalDate classDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "total_slots", nullable = false)
    private int totalSlots;

    @Column(name = "available_slots", nullable = false)
    private int availableSlots;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_type_id")
    private SessionType sessionType;

    /** Set by the gym when scheduling the class. Null = free / price TBD. */
    @Column(name = "price_egp", precision = 10, scale = 2)
    private BigDecimal priceEgp;

    /** US-62a — false once the gym deactivates it; removed from client
     *  booking/availability but kept as a historical row. */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /** The coach was suspended and the class taken off them (phase_be). Listed
     *  to clients as "coach being replaced" and closed to registration (waitlist
     *  only) until the gym assigns a coach, which clears it; cancelled if still
     *  set at start − 2h (phase_bl). A class scheduled with no coach is not this. */
    @Column(name = "needs_new_coach", nullable = false)
    @Builder.Default
    private Boolean needsNewCoach = false;

    /** Whose suspension set needsNewCoach (phase_bm). Reinstating that coach
     *  hands the class back if it is still waiting; only meaningful while
     *  needsNewCoach is true. */
    @Column(name = "unassigned_suspended_coach_id")
    private Long unassignedSuspendedCoachId;
    /** Still waiting for a new coach at start − 2h, so the job cancelled it
     *  (phase_bl, ClassNoCoachCancellationScheduler). Set once; the row stays
     *  inactive and flagged, so it can never take a coach again. */
    @Column(name = "cancelled_no_coach_at")
    private LocalDateTime cancelledNoCoachAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
