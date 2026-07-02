package com.example.fitlink.user.model;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.specialty.model.Specialty;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * Coach-specific profile (US-02). Requires admin review before activation
 * (US-01b, reviewed in US-10a). May be independent, online, or affiliated
 * with a Gym (nullable FK, populated when hired via US-03c).
 */
@Entity
@Table(name = "coach_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoachProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(length = 2000)
    private String bio;

    @Column(name = "is_independent", nullable = false)
    @Builder.Default
    private Boolean isIndependent = true;

    @Column(name = "offers_online", nullable = false)
    @Builder.Default
    private Boolean offersOnline = false;

    /** Base city for in-person discovery (US-03a). Independent of any gym affiliation. */
    @Column(length = 100)
    private String city;

    /** Null while independent; set once hired by a gym (US-03c). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "affiliated_gym_id")
    private Gym affiliatedGym;

    /**
     * Cut of each booking the gym receives when this coach is affiliated.
     * No fixed platform-wide rule - set by admin per the verbal agreement
     * between the gym and this specific coach. Null/irrelevant if independent.
     */
    @Column(name = "gym_revenue_share_percentage", precision = 5, scale = 2)
    private java.math.BigDecimal gymRevenueSharePercentage;

    // @ManyToMany because one coach can have several specialties, and one
    // specialty (e.g. "Padel Conditioning") applies to many coaches.
    // @JoinTable tells Hibernate to manage this via a separate junction
    // table (coach_specialties) rather than a column on either side -
    // that's the only way to model many-to-many in a relational DB.
    @ManyToMany
    @JoinTable(
            name = "coach_specialties",
            joinColumns = @JoinColumn(name = "coach_profile_id"),       // FK pointing back to this coach
            inverseJoinColumns = @JoinColumn(name = "specialty_id")     // FK pointing to the specialty
    )
    @Builder.Default
    private Set<Specialty> specialties = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 20)
    @Builder.Default
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    /** Set to true once the coach has seen their rejection reason on first login.
     *  After this, the rejection modal is never shown again. */
    @Column(name = "rejection_seen", nullable = false)
    @Builder.Default
    private Boolean rejectionSeen = false;

    @Column(name = "experience_years")
    private Integer experienceYears;

    @Column(name = "experience_description", length = 500)
    private String experienceDescription;

    /** Base64-encoded certification PDF, stored for admin review. */
    @Column(name = "certification_pdf", columnDefinition = "TEXT")
    private String certificationPdf;

    /** PENDING until admin explicitly approves or rejects. Visible to owner
     *  and admin in PENDING/APPROVED; hidden everywhere when REJECTED. */
    @Column(name = "certification_pdf_status", length = 10)
    @Builder.Default
    private String certificationPdfStatus = "PENDING";

    @Column(name = "certification_pdf_rejection", length = 300)
    private String certificationPdfRejection;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
