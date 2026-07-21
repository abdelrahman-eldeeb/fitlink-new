package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.SessionNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SessionNoteRepository extends JpaRepository<SessionNote, Long> {

    @Query("SELECT n FROM SessionNote n WHERE n.booking.id = :bookingId")
    Optional<SessionNote> findByBookingId(@Param("bookingId") Long bookingId);
}
