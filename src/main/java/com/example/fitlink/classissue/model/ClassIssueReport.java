package com.example.fitlink.classissue.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.schedule.model.ClassSchedule;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A gym flagging a whole class for admin review - distinct from a Dispute,
 * which is always raised by an affected client against one specific
 * booking/class-registration for a possible refund. This has no single
 * payer and no refund target, just "something went wrong here, please look
 * into it."
 */
@Entity
@Table(name = "class_issue_reports")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ClassIssueReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_schedule_id", nullable = false)
    private ClassSchedule classSchedule;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @Column(length = 1000, nullable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private ClassIssueStatus status = ClassIssueStatus.OPEN;

    @Column(name = "resolution_notes", length = 1000)
    private String resolutionNotes;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;
}
