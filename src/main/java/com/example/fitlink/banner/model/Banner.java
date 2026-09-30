package com.example.fitlink.banner.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * One promotional banner on one role's home page (phase_bw).
 *
 * Each banner is its own row; an audience holds as many as the admin makes,
 * ordered by {@link #displayOrder} within that audience only.
 *
 * The image is a base64 data URL in a TEXT column, like HeroSlide, Gym.coverImage
 * and CoachProfile.photoImage — there is no object store in this deployment
 * (StorageProvider has only its in-memory stand-in), and the image belongs to
 * this row alone, so deleting the row deletes the image.
 *
 * The destination record is referenced by id only ({@link #destinationId}),
 * never copied: a banner for a coach shows whatever that coach's profile says
 * when it is opened. It cannot be a foreign key because it points at one of
 * three tables; the service validates it on write and hides the banner on read
 * once the record stops being open to clients.
 */
@Entity
@Table(name = "banners")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Banner {

    public static final int TITLE_MAX = 80;
    public static final int DESCRIPTION_MAX = 200;
    public static final int CTA_MAX = 30;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private BannerAudience audience;

    /** Which app language shows it. Order is kept per audience AND language. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 2)
    private BannerLanguage language;

    @Column(nullable = false, length = TITLE_MAX)
    private String title;

    @Column(length = DESCRIPTION_MAX)
    private String description;

    @Column(columnDefinition = "TEXT")
    private String image;

    /** The file in R2 (phase_bz). When set it wins over {@link #image}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "image_file_id")
    private com.example.fitlink.file.model.StoredFile imageFile;

    /** Null exactly when the destination is NONE. */
    @Column(name = "cta_text", length = CTA_MAX)
    private String ctaText;

    @Enumerated(EnumType.STRING)
    @Column(name = "destination_type", nullable = false, length = 30)
    private BannerDestination destinationType;

    /** The coach profile, gym or class schedule id; null for a screen. */
    @Column(name = "destination_id")
    private Long destinationId;

    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private BannerStatus status;

    /** Null = shown from the moment it is active. Africa/Cairo wall time. */
    @Column(name = "starts_at")
    private LocalDateTime startsAt;

    /** Null = never expires. */
    @Column(name = "ends_at")
    private LocalDateTime endsAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
