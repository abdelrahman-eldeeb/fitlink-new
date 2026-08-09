package com.example.fitlink.user.model;

import com.example.fitlink.gym.model.Gym;
import jakarta.persistence.*;
import lombok.*;

/**
 * One place a coach has trained clients, and for how long.
 *
 * Either {@code gym} (a gym on the platform, chosen from a dropdown) or
 * {@code gymName} (free text for somewhere not listed) is set — never both.
 * Storing the platform reference where one exists means a gym's page can later
 * show who has worked there without string-matching names.
 *
 * Tenure is years only. Months would be more precise but turns a two-field row
 * into a four-field one on a phone, for accuracy nobody reading a coach profile
 * needs.
 */
@Entity
@Table(name = "coach_training_history")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoachTrainingHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    /** The platform gym, when the coach picked one from the list. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id")
    private Gym gym;

    /** Free-text name, when the place isn't on the platform. */
    @Column(name = "gym_name", length = 200)
    private String gymName;

    @Column(name = "start_year", nullable = false)
    private Integer startYear;

    @Column(name = "end_year", nullable = false)
    private Integer endYear;
}
