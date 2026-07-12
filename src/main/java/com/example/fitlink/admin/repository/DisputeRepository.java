package com.example.fitlink.admin.repository;

import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DisputeRepository extends JpaRepository<Dispute, Long> {

    /** Used by DisputeServiceImpl.listOpen() */
    List<Dispute> findByStatus(DisputeStatus status);

    /** Session booking disputes */
    @Query("SELECT d FROM Dispute d WHERE d.booking.id = :bookingId")
    Optional<Dispute> findByBookingId(@Param("bookingId") Long bookingId);

    /** Gym class registration disputes */
    @Query("SELECT d FROM Dispute d WHERE d.classRegistration.id = :classRegId")
    Optional<Dispute> findByClassRegistrationId(@Param("classRegId") Long classRegId);
}
