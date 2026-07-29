package com.example.fitlink.reschedule.model;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** US-60a/US-60b — a proposed new time for a confirmed booking. The
 *  proposed slot is reserved (isBooked = true) the moment this is created,
 *  so it can't be double-booked while the other party decides; rejecting
 *  or the slot never being approved frees it back up. */
@Entity
@Table(name = "reschedule_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RescheduleRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proposed_slot_id", nullable = false)
    private AvailabilitySlot proposedSlot;

    @Enumerated(EnumType.STRING)
    @Column(name = "requested_by", nullable = false, length = 10)
    private RescheduleRequester requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private RescheduleStatus status = RescheduleStatus.PENDING;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;
}
