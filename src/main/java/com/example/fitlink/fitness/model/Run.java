package com.example.fitlink.fitness.model;

import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * One run in a client's My Runs — FitLink's own record of it (phase_cf).
 *
 * <p>Imported runs are copies the client owns inside FitLink: once stored they
 * are read from here, never from the provider, so they stay viewable with the
 * provider disconnected, revoked or down. {@code (user, source,
 * sourceActivityId)} is unique, so importing the same activity again updates
 * this row instead of adding one.
 *
 * <p>Rows are written by {@code StravaSyncService.upsert} (an INSERT … ON
 * CONFLICT, so a concurrent sync and webhook cannot race a duplicate in);
 * this entity is used to read them.
 */
@Entity
@Table(name = "runs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Run {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private RunSource source;

    @Column(name = "source_activity_id", length = 64)
    private String sourceActivityId;

    private String name;

    @Column(name = "sport_type", length = 40)
    private String sportType;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "distance_meters")
    private Double distanceMeters;

    @Column(name = "moving_time_seconds")
    private Integer movingTimeSeconds;

    @Column(name = "elapsed_time_seconds")
    private Integer elapsedTimeSeconds;

    @Column(name = "average_speed_mps")
    private Double averageSpeedMps;

    @Column(name = "max_speed_mps")
    private Double maxSpeedMps;

    @Column(name = "total_elevation_gain_meters")
    private Double totalElevationGainMeters;

    @Column(name = "average_heartrate")
    private Double averageHeartrate;

    @Column(name = "max_heartrate")
    private Double maxHeartrate;

    private Double calories;

    @Column(name = "start_latitude")
    private Double startLatitude;

    @Column(name = "start_longitude")
    private Double startLongitude;

    @Column(name = "end_latitude")
    private Double endLatitude;

    @Column(name = "end_longitude")
    private Double endLongitude;

    /** Google encoded polyline, as the provider sent it. */
    @Column(name = "route_polyline", columnDefinition = "text")
    private String routePolyline;

    @Column(columnDefinition = "text")
    private String description;

    /** Set when the provider reported the activity deleted; such rows are
     *  hidden from every My Runs read. */
    @Column(name = "source_deleted_at")
    private LocalDateTime sourceDeletedAt;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private LocalDateTime updatedAt = LocalDateTime.now();
}
