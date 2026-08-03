package com.example.fitlink.user.model;

import jakarta.persistence.*;
import lombok.*;

/** One trainer a client has worked with. Exactly one of {@code coach} (a coach
 *  on the platform) or {@code otherName} (free text for someone who isn't) is
 *  set — replacing the single previousCoachProfileId/previousTrainerOther pair,
 *  since clients routinely have more than one. */
@Entity
@Table(name = "client_previous_trainers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientPreviousTrainer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coach;

    @Column(name = "other_name", length = 150)
    private String otherName;

    /** Display label regardless of which side is set. */
    public String displayName() {
        return coach != null ? coach.getUser().getFullName() : otherName;
    }
}
