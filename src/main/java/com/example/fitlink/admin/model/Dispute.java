package com.example.fitlink.admin.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "disputes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Dispute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Set for session booking disputes; null for class disputes. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    /** Set for gym class registration disputes; null for booking disputes. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_registration_id")
    private ClassRegistration classRegistration;

    /** Set for coach package disputes; null otherwise. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id")
    private ClientPackage clientPackage;

    /** Set for gym membership disputes; null otherwise. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_membership_id")
    private ClientMembership clientMembership;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "raised_by_user_id", nullable = false)
    private User raisedBy;

    @Column(nullable = false, length = 1000)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private DisputeStatus status = DisputeStatus.OPEN;

    @Column(name = "resolution_notes", length = 1000)
    private String resolutionNotes;

    @Column(name = "refund_issued", nullable = false)
    @Builder.Default
    private Boolean refundIssued = false;

    /** What the client actually handed over for the disputed thing, snapshotted
     *  when the admin rules. Kept because the live figure stops being readable
     *  afterwards — a fully refunded payment is no longer counted — and because
     *  "paid 500, granted 40%, got 200" is the record of the decision. */
    @Column(name = "paid_amount", precision = 10, scale = 2)
    private java.math.BigDecimal paidAmount;

    /** How much of what the client paid the admin decided to give back, 0 < p
     *  <= 100. An admin who thinks the complaint is half-valid can grant 40%
     *  rather than being forced to choose between all and nothing. Null until
     *  a refund is granted. */
    @Column(name = "refund_percentage", precision = 5, scale = 2)
    private java.math.BigDecimal refundPercentage;

    /** The EGP the client is owed — {@code refundPercentage} of what they
     *  actually paid, resolved to an exact figure at the moment the admin
     *  grants it. Stored rather than recomputed at redemption because it is
     *  also the figure taken back off the coach and gym: the two sides have to
     *  be the same number, not two roundings of the same sum. */
    @Column(name = "refund_amount", precision = 10, scale = 2)
    private java.math.BigDecimal refundAmount;

    /** True once the client has redeemed an issued refund to their credit balance. */
    @Column(nullable = false)
    @Builder.Default
    private Boolean redeemed = false;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
