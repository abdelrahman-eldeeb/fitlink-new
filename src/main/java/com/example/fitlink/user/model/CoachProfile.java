package com.example.fitlink.user.model;

import com.example.fitlink.common.validation.StoredUrlPolicy;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.specialty.model.Specialty;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

@Entity
@Table(name = "coach_profiles")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CoachProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(length = 2000)
    private String bio;

    /**
     * Base64-encoded profile photo (data URL), shown on the coach's card in
     * search results and at the top of their profile. Stored inline like
     * Gym.coverImage — there is no object store in this deployment.
     */
    @Column(name = "photo_image", columnDefinition = "TEXT")
    private String photoImage;

    /** The file in R2 (phase_bz). When set it wins over {@link #photoImage}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "photo_file_id")
    private com.example.fitlink.file.model.StoredFile photoFile;

    @Column(name = "is_independent", nullable = false)
    @Builder.Default
    private Boolean isIndependent = true;

    @Column(name = "offers_online", nullable = false)
    @Builder.Default
    private Boolean offersOnline = false;

    /** Coach-side toggle — when true, gyms can no longer send this coach a
     *  GymInvitation ("job offer"). Does not affect the coach's own ability
     *  to apply to open positions themselves. */
    @Column(name = "block_job_offers", nullable = false)
    @Builder.Default
    private Boolean blockJobOffers = false;

    @Column(length = 100)
    private String city;

    /** Link to a gym that is registered on the FitLink platform. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "affiliated_gym_id")
    private Gym affiliatedGym;

    /**
     * Where the coach trains — their fixed registered location, set only by
     * the coach (a pin on their profile). Never a client's position, never the
     * coach's device GPS. Both null or both set (chk_coach_profiles_location).
     */
    private Double latitude;
    private Double longitude;

    /** Name of a gym that is NOT on the FitLink platform ("Other" option). */
    @Column(name = "affiliated_gym_name", length = 200)
    private String affiliatedGymName;

    @Column(name = "gym_revenue_share_percentage", precision = 5, scale = 2)
    private BigDecimal gymRevenueSharePercentage;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 20)
    @Builder.Default
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    /** When the account was rejected; null otherwise. Thirty days on, the
     *  coach's certificates are deleted from storage (phase_ca). */
    @Column(name = "rejected_at")
    private java.time.LocalDateTime rejectedAt;

    @Column(name = "rejection_seen", nullable = false)
    @Builder.Default
    private Boolean rejectionSeen = false;

    /** US-44 — minimum hours of advance notice a client must give when
     *  booking this coach; null means no minimum. */
    @Column(name = "min_notice_hours")
    private Integer minNoticeHours;

    @Column(name = "experience_years")
    private Integer experienceYears;

    @Column(name = "experience_description", length = 500)
    private String experienceDescription;

    /**
     * The coach's Egyptian national ID number (phase_cd), given at sign-up for
     * admin review. Identity data, so it is stored only encrypted (TokenCipher,
     * AES-GCM) and is in no response but the admin's single-coach reveal
     * (GET /api/admin/coaches/{id}/national-id). Null for coaches who signed up
     * before it was asked for.
     */
    @Column(name = "national_id_encrypted", length = 255)
    private String nationalIdEncrypted;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "coach_specialties",
            joinColumns = @JoinColumn(name = "coach_profile_id"),
            inverseJoinColumns = @JoinColumn(name = "specialty_id")
    )
    private Set<Specialty> specialties;

    /** US-13a/US-14 — denormalized from coach_ratings, recomputed on each new rating. */
    @Column(name = "average_rating", precision = 3, scale = 2)
    private BigDecimal averageRating;

    @Column(name = "rating_count", nullable = false)
    @Builder.Default
    private Integer ratingCount = 0;

    /** US-14 — true once averageRating >= CoachRatingServiceImpl.TOP_COACH_THRESHOLD. */
    @Column(name = "is_verified_top_coach", nullable = false)
    @Builder.Default
    private Boolean isVerifiedTopCoach = false;

    /** US-58a — mirrors ClientProfile.creditBalance: a signed ledger. Debited
     *  when the coach cancels a confirmed session, credited with late-cancel
     *  compensation and with the coach's side of every session and package
     *  payment (and their share of a class) once the money is real. */
    @Column(name = "credit_balance", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal creditBalance = BigDecimal.ZERO;

    /** US-58b — incremented each time this coach cancels a confirmed
     *  session; at STRIKE_THRESHOLD the coach is auto-flagged for admin
     *  review (see CoachCancellationServiceImpl). Reset by an admin. */
    @Column(name = "cancellation_strikes", nullable = false)
    @Builder.Default
    private Integer cancellationStrikes = 0;

    /** US-58b — set once cancellationStrikes crosses the threshold; visible
     *  to admins as a review flag, independent of account suspension. */
    @Column(name = "flagged_for_review", nullable = false)
    @Builder.Default
    private Boolean flaggedForReview = false;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /**
     * The last line of defence, and the only one that cannot be walked past.
     *
     * <p>Validating at the service was correct and incomplete: it holds for the
     * call sites that exist, and says nothing about the next endpoint, the next
     * admin tool or the next import script. Hibernate runs this on every insert
     * and update, so the rule belongs to the data rather than to whoever
     * remembered to call it.
     *
     * <p>Verified against the live database before this was added — every
     * existing row already conforms, so no stored record becomes unsaveable.
     */
    @jakarta.persistence.PrePersist
    @jakarta.persistence.PreUpdate
    void validateStoredMedia() {
        StoredUrlPolicy.validate(photoImage, "Photo URL");
    }

}
