package com.example.fitlink.gym.model;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * The gym as a business entity (US-01c) - distinct from the User who manages it.
 * Requires admin approval before being listed (US-10a), same as coaches.
 */
@Entity
@Table(name = "gyms")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Gym {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The user who registered/manages this gym. @ManyToOne because in
    // theory one manager User could run multiple Gym rows, even though our
    // current registration flow only ever creates one.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_user_id", nullable = false)
    private User manager;

    @Column(name = "business_name", nullable = false, length = 200)
    private String businessName;

    // The gym's official commercial/business registration number (issued by
    // the Egyptian government). Admin checks this during US-10a approval to
    // confirm it's a real, legally registered business.
    @Column(name = "registration_number", nullable = false, length = 100)
    private String registrationNumber;

    @Column(nullable = false, length = 255)
    private String address;

    @Column(nullable = false, length = 100)
    private String city;

    // GPS coordinates, used for map display and "gyms near me" distance
    // calculations. Nullable for now since not every gym registration flow
    // necessarily captures them yet.
    private Double latitude;

    private Double longitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 20)
    @Builder.Default
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
