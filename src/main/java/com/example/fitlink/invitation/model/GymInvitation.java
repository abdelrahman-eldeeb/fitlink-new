package com.example.fitlink.invitation.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.model.GymPosition;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import java.time.LocalDateTime;

@Entity
@Table(name = "gym_invitations")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class GymInvitation {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "position_id")
    private GymPosition position;

    @Column(length = 500)
    private String message;

    /** Gym's contact email included so coach knows exactly who to respond to. */
    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private InvitationStatus status = InvitationStatus.PENDING;

    /** WITHDRAWN by its gym's suspension (phase_bm): reinstating the gym makes
     *  it PENDING again where that still makes sense, and clears this. */
    @Column(name = "withdrawn_by_suspension", nullable = false)
    @Builder.Default
    private Boolean withdrawnBySuspension = false;

    @CreationTimestamp
    @Column(name = "sent_at", updatable = false)
    private LocalDateTime sentAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;
}
