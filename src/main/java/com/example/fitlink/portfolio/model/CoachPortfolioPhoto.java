package com.example.fitlink.portfolio.model;

import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** US-42a — a coach's transformation/before-after photo. consentConfirmed
 *  must be true at creation time: the coach is attesting they obtained the
 *  depicted client's consent to share the photo publicly. */
@Entity
@Table(name = "coach_portfolio_photos")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CoachPortfolioPhoto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    /** Base64-encoded image (data URL). */
    @Column(name = "image_data", columnDefinition = "TEXT")
    private String imageData;

    /** The file in R2 (phase_bz). When set it wins over {@link #imageData}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "image_file_id")
    private com.example.fitlink.file.model.StoredFile imageFile;

    @Column(length = 300)
    private String caption;

    @Column(name = "consent_confirmed", nullable = false)
    private Boolean consentConfirmed;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
