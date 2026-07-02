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

    /** How many bookable slots to generate per clock hour.
     *  1 = one 60-minute slot per hour; 2 = two 30-minute slots; etc. */
    @Column(name = "slots_per_hour", nullable = false)
    @Builder.Default
    private Integer slotsPerHour = 1;

    /** Max simultaneous clients per slot (1 = individual, >1 = group). */
    @Column(name = "max_clients_per_slot", nullable = false)
    @Builder.Default
    private Integer maxClientsPerSlot = 1;
}
