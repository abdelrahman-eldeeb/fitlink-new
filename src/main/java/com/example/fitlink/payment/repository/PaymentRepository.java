package com.example.fitlink.payment.repository;

import com.example.fitlink.payment.model.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Query("SELECT p FROM Payment p WHERE p.booking.id = :bookingId")
    Optional<Payment> findByBookingId(@Param("bookingId") Long bookingId);

    /** US-29a — a coach's direct (non-package/membership) session earnings. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.id = :coachId AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedByCoachIdSince(@Param("coachId") Long coachId, @Param("since") LocalDateTime since);

    /** US-30a — a gym's cut of its affiliated coaches' direct session payments. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.affiliatedGym.id = :gymId AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedByGymIdSince(@Param("gymId") Long gymId, @Param("since") LocalDateTime since);

    /** US-32a — platform-wide. */
    @Query("SELECT p FROM Payment p WHERE p.status = 'COMPLETED' AND p.paidAt >= :since")
    List<Payment> findCompletedSince(@Param("since") LocalDateTime since);
}
