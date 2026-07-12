package com.example.fitlink.dispute.repository;

import com.example.fitlink.dispute.model.Dispute;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DisputeRepository extends JpaRepository<Dispute, Long> {

    @Query("SELECT d FROM Dispute d WHERE d.booking.id = :bookingId")
    Optional<Dispute> findByBookingId(@Param("bookingId") Long bookingId);

    @Query("SELECT d FROM Dispute d WHERE d.classRegistration.id = :classRegId")
    Optional<Dispute> findByClassRegistrationId(@Param("classRegId") Long classRegId);

    @Query("SELECT d FROM Dispute d WHERE d.status = 'OPEN' ORDER BY d.createdAt ASC")
    List<Dispute> findAllOpen();
}
