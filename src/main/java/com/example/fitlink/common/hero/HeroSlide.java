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
 * The image is a public file in R2 (phase_bz); {@link #image} keeps the inline
 * data URL of a slide uploaded before that, until it is migrated.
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

    /** The file in R2 (phase_bz). When set it wins over {@link #image}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "image_file_id")
    private com.example.fitlink.file.model.StoredFile imageFile;
}
