package com.example.fitlink.admin.repository;

import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DisputeRepository extends JpaRepository<Dispute, Long> {

    List<Dispute> findByStatus(DisputeStatus status);

    /** booking is a @ManyToOne Booking entity — traversal via @Query. */
    @Query("SELECT d FROM Dispute d WHERE d.booking.id = :bookingId")
    Optional<Dispute> findByBookingId(@Param("bookingId") Long bookingId);
}
