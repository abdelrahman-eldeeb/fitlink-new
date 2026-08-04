package com.example.fitlink.common.hero;

import jakarta.persistence.*;
import lombok.*;

/**
 * One slide of the sign-up slideshow, whose artwork the admin owns.
 *
 * There are exactly three rows, one per audience the product serves, keyed by
 * {@link HeroSlot}. The slot is the primary key rather than a generated id
 * because the set is fixed: the app asks for CLIENT, COACH and GYM by name, and
 * nothing should ever be able to create a fourth or leave a gap.
 *
 * The image is stored inline as a base64 data URL, matching Gym.coverImage and
 * CoachProfile.photoImage — there is no object store in this deployment.
 */
@Entity
@Table(name = "hero_slides")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HeroSlide {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "slot", nullable = false, length = 20)
    private HeroSlot slot;

    @Column(name = "image", columnDefinition = "TEXT")
    private String image;
}
