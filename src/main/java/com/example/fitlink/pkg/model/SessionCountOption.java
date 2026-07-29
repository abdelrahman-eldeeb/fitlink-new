package com.example.fitlink.pkg.model;

import jakarta.persistence.*;
import lombok.*;

/**
 * Admin-editable list of session-count choices offered when a client
 * searches/filters for a session-count-based package (Explore "Refine").
 * Deliberately separate from any specific coach's actual package offerings.
 */
@Entity
@Table(name = "session_count_options")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SessionCountOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_count", nullable = false, unique = true)
    private Integer sessionCount;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}
