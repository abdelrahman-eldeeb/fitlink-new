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

    /** Which formats this package's sessions can be taken in — see
     *  {@link PackageDelivery}. Independent coaches place any of the three
     *  themselves; a gym-affiliated coach places only ONLINE, and the gym places
     *  IN_PERSON on their behalf. Checked against the booking's sessionType
     *  (ONLINE/ASSESSMENT_ONLINE vs INDIVIDUAL/ASSESSMENT_IN_PERSON) whenever
     *  credit is spent. */
    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_mode", nullable = false, length = 12)
    @Builder.Default
    private PackageDelivery deliveryMode = PackageDelivery.IN_PERSON;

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
