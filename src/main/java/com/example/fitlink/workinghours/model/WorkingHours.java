package com.example.fitlink.workinghours.model;

import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalTime;

@Entity
@Table(name = "working_hours")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class WorkingHours {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, length = 10)
    private DayOfWeek dayOfWeek;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    /**
     * How long one bookable slot runs, in minutes.
     *
     * Replaces the old slotsPerHour, which could only express durations that
     * divide 60 exactly — a 45-minute session had no representation at all.
     * The final slot of a shift may be shorter than this when the shift doesn't
     * divide evenly; see WorkingHoursService.generateSlots.
     */
    @Column(name = "slot_duration_minutes", nullable = false)
    @Builder.Default
    private Integer slotDurationMinutes = 60;

    /** Max simultaneous clients per slot (1 = individual, >1 = group). */
    @Column(name = "max_clients_per_slot", nullable = false)
    @Builder.Default
    private Integer maxClientsPerSlot = 1;

    /**
     * Online and in-person schedules are kept separately, so a coach can run
     * (say) evenings online and mornings at a gym. A coach cannot be in both at
     * once, which is why the two schedules are not allowed to overlap on the
     * same day.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_mode", nullable = false, length = 20)
    @Builder.Default
    private DeliveryMode deliveryMode = DeliveryMode.IN_PERSON;
}
