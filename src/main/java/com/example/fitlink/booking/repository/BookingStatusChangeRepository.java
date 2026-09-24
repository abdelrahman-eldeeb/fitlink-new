package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.BookingStatusChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BookingStatusChangeRepository extends JpaRepository<BookingStatusChange, Long> {

    @Query("SELECT c FROM BookingStatusChange c LEFT JOIN FETCH c.actor "
            + "WHERE c.booking.id = :bookingId ORDER BY c.changedAt, c.id")
    List<BookingStatusChange> findByBookingId(@Param("bookingId") Long bookingId);

    /** Whether an admin ever took this booking out of COMPLETED — the
     *  completion's side effects already ran once and must not run again. */
    @Query("SELECT COUNT(c) > 0 FROM BookingStatusChange c "
            + "WHERE c.booking.id = :bookingId AND c.fromStatus = 'COMPLETED'")
    boolean wasReopened(@Param("bookingId") Long bookingId);
}
