package com.example.fitlink.user.model;

import com.example.fitlink.gym.model.Gym;
import jakarta.persistence.*;
import lombok.*;

/** One gym a client trains (or trained) at. Same shape as
 *  {@link ClientPreviousTrainer}: either a platform gym or free text. */
@Entity
@Table(name = "client_training_gyms")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientTrainingGym {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id")
    private Gym gym;

    @Column(name = "other_name", length = 150)
    private String otherName;

    public String displayName() {
        return gym != null ? gym.getBusinessName() : otherName;
    }
}
