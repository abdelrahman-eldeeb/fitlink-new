package com.example.fitlink.specialty.model;

import jakarta.persistence.*;
import lombok.*;

/**
 * Minimal specialty tag used to filter coach discovery in US-03a and to
 * categorize open gym positions in US-03c. Full admin CRUD lifecycle for this
 * list is out of scope for this story batch (see later US-23/US-24) - here it
 * exists only as a lookup table coaches can be tagged with.
 */
@Entity
@Table(name = "specialties")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Specialty {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}
