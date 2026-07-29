package com.example.fitlink.waitlist.model;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** US-43a/US-43b — a client waiting for a fully-booked coach slot or full
 *  gym class. Exactly one of availabilitySlot/classSchedule is set,
 *  matching targetType. */
@Entity
@Table(name = "waitlist_entries")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class WaitlistEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 20)
    private WaitlistTargetType targetType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "availability_slot_id")
    private AvailabilitySlot availabilitySlot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_schedule_id")
    private ClassSchedule classSchedule;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private WaitlistStatus status = WaitlistStatus.WAITING;

    /** Set when status flips to OFFERED; the client has until this instant
     *  to confirm before WaitlistExpiryScheduler marks it EXPIRED. */
    @Column(name = "offer_expires_at")
    private LocalDateTime offerExpiresAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
