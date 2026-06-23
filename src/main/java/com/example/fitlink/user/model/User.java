package com.example.fitlink.user.model;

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

    // The id Google's OAuth returns - this is how we recognize a returning
    // user on sign-in without ever storing or checking a password.
    @Column(name = "google_id", nullable = false, length = 128)
    private String googleId;

    @Column(nullable = false, length = 255)
    private String email;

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

    // Hibernate sets these automatically on insert/update - we never set
    // them ourselves anywhere in the code.
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
