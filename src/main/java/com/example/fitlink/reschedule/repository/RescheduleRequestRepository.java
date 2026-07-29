package com.example.fitlink.reschedule.repository;

import com.example.fitlink.reschedule.model.RescheduleRequest;
import com.example.fitlink.reschedule.model.RescheduleStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RescheduleRequestRepository extends JpaRepository<RescheduleRequest, Long> {

    Optional<RescheduleRequest> findByBookingIdAndStatus(Long bookingId, RescheduleStatus status);

    @Query("SELECT r FROM RescheduleRequest r WHERE r.booking.id = :bookingId ORDER BY r.createdAt DESC")
    List<RescheduleRequest> findByBookingId(@Param("bookingId") Long bookingId);
}
