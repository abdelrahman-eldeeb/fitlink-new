package com.example.fitlink.health.model;

import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A free-text note on a client's physical or medical condition (US-09a).
 * noteType distinguishes an injury/limitation from a general medical note
 * (allergies, chronic conditions, medications) so coaches get full context,
 * not just injuries.
 */
@Entity
@Table(name = "health_notes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HealthNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @Enumerated(EnumType.STRING)
    @Column(name = "note_type", nullable = false, length = 20)
    private NoteType noteType;

    @Column(nullable = false, length = 1000)
    private String description;

    @CreationTimestamp
    @Column(name = "recorded_at", updatable = false)
    private LocalDateTime recordedAt;
}
