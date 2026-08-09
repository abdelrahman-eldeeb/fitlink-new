package com.example.fitlink.booking.model;

import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.workinghours.model.DeliveryMode;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * A single bookable time slot manually set by a coach (US-05a). Flipped to
 * booked when a client confirms a Booking against it.
 */
@Entity
@Table(name = "availability_slots")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AvailabilitySlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Column(name = "slot_date", nullable = false)
    private LocalDate slotDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "is_booked", nullable = false)
    @Builder.Default
    private Boolean isBooked = false;

    /** How many clients can book this slot simultaneously. Default 1 (individual).
     *  Set from WorkingHours.maxClientsPerSlot when auto-generating. */
    @Column(name = "max_clients", nullable = false)
    @Builder.Default
    private Integer maxClients = 1;

    /** Whether this slot is delivered online or in person, carried over from
     *  the working-hours shift that generated it (phase Q). */
    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_mode", nullable = false, length = 20)
    @Builder.Default
    private DeliveryMode deliveryMode = DeliveryMode.IN_PERSON;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
