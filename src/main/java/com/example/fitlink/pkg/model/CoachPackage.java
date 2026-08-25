package com.example.fitlink.pkg.model;

import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** US-16a — a coach-defined package offering: either a fixed number of
 *  sessions, or unlimited access for a fixed number of days. */
@Entity
@Table(name = "coach_packages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoachPackage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "package_type", nullable = false, length = 20)
    private PackageType packageType;

    @Column(name = "session_count")
    private Integer sessionCount;

    @Column(name = "duration_days")
    private Integer durationDays;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    /** Independent coaches place either kind themselves. Gym-affiliated coaches can
     *  only place isOnline=true packages themselves; the gym places isOnline=false
     *  ones on their behalf. Only usable for a booking whose sessionType matches
     *  (ONLINE/ASSESSMENT_ONLINE vs INDIVIDUAL/ASSESSMENT_IN_PERSON). */
    @Column(name = "is_online", nullable = false)
    @Builder.Default
    private Boolean isOnline = false;

    /** Buying this entitles the client to ask the coach for a diet plan for any
     *  day the package is still alive. Settable only by a coach holding an
     *  APPROVED nutrition certification, checked at creation — a certificate
     *  revoked later stops new sales but leaves sold packages intact. */
    @Column(name = "includes_diet_plan", nullable = false)
    @Builder.Default
    private Boolean includesDietPlan = false;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
