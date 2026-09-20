package com.example.fitlink.user.model;

import com.example.fitlink.common.validation.StoredUrlPolicy;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Base account record shared by every role (client, coach, gym manager, admin).
 * Created via Google OAuth (US-01a/b/c). Role-specific data lives in ClientProfile,
 * CoachProfile, or Gym (US-02) - this table only holds what's common to everyone.
 *
 * @Entity tells Hibernate "this class maps to a table." @Table names that
 * table explicitly (otherwise it would default to "user", which is a
 * reserved word in Postgres and would break).
 */
@Entity
@Table(name = "users", uniqueConstraints = {
        // These create actual UNIQUE constraints in Postgres, not just
        // application-level checks - the DB itself rejects a duplicate.
        @UniqueConstraint(columnNames = "google_id"),
        @UniqueConstraint(columnNames = "email")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    // IDENTITY means Postgres assigns the id itself (auto-increment),
    // matching the BIGSERIAL primary key in the schema.
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The id Google's OAuth returns - nullable now, since an account can be
    // created with a password instead. Postgres allows multiple NULLs in a
    // UNIQUE column (NULL is never "equal" to another NULL), so this stays
    // compatible with the existing unique constraint below.
    @Column(name = "google_id", length = 128)
    private String googleId;

    @Column(nullable = false, length = 255)
    private String email;

    // Always set for any NEW account (mandatory in AuthServiceImpl/
    // GymServiceImpl) - stays nullable at the DB level only so older rows
    // created before this rule existed don't violate a NOT NULL
    // constraint. Always a BCrypt hash, never the plaintext password, and
    // never returned in any response DTO (UserResponse has no field for it).
    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "phone_number", length = 30)
    private String phoneNumber;

    @Column(name = "profile_image_url", length = 500)
    private String profileImageUrl;

    // Lives here (not on ClientProfile) because any role might want to set
    // it, not just clients.
    @Column(name = "date_of_birth")
    private java.time.LocalDate dateOfBirth;

    /** Stored on User (not just ClientProfile) since all roles need it for BMR
     *  and age validation at registration. 'male' or 'female'. */
    @Column(length = 10)
    private String gender;

    // @Enumerated(EnumType.STRING) stores the enum as its name ("CLIENT",
    // "COACH", ...) in the DB column, not as a number. Numbers would break
    // silently if you ever reorder the enum's values - strings don't.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    // @Builder.Default makes sure this default actually applies when using
    // the Lombok builder - without it, builder-created objects would get
    // null here instead of ACTIVE, since Lombok's builder bypasses normal
    // field initializers.
    @Builder.Default
    private UserStatus status = UserStatus.ACTIVE;

    /** US-35a — why this account is suspended; null when ACTIVE. */
    @Column(name = "suspension_reason", length = 500)
    private String suspensionReason;

    /** US-35a — null means permanent (or n/a while ACTIVE); non-null means the
     *  suspension auto-lifts at this instant (see SuspensionExpiryScheduler). */
    @Column(name = "suspended_until")
    private LocalDateTime suspendedUntil;

    /** When the current suspension began — "suspended since" on the appeal
     *  screen (phase_bn). Null while ACTIVE, and on suspensions older than it. */
    @Column(name = "suspended_at")
    private LocalDateTime suspendedAt;

    /** US-33b — true when the system (not an admin) applied this suspension
     *  after the report threshold was hit, so admins can tell auto- from
     *  manual suspensions in the review queue. */
    @Column(name = "auto_suspended", nullable = false)
    @Builder.Default
    private Boolean autoSuspended = false;

    /** US-33b — count of disputes raised against this account (as the coach
     *  on a booking, or the gym manager on a class). Resets to 0 whenever an
     *  admin reactivates the account. */
    @Column(name = "report_count", nullable = false)
    @Builder.Default
    private Integer reportCount = 0;

    // Hibernate sets these automatically on insert/update - we never set
    // them ourselves anywhere in the code.
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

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
        StoredUrlPolicy.validate(profileImageUrl, "Profile image URL");
    }

}
