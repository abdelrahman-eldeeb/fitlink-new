package com.example.fitlink.waitlist.repository;

import com.example.fitlink.waitlist.model.WaitlistEntry;
import com.example.fitlink.waitlist.model.WaitlistStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface WaitlistEntryRepository extends JpaRepository<WaitlistEntry, Long> {

    @Query("SELECT w FROM WaitlistEntry w WHERE w.client.id = :clientProfileId ORDER BY w.createdAt DESC")
    List<WaitlistEntry> findByClientId(@Param("clientProfileId") Long clientProfileId);

    Optional<WaitlistEntry> findByClientIdAndAvailabilitySlotIdAndStatusIn(
            Long clientProfileId, Long availabilitySlotId, List<WaitlistStatus> statuses);

    Optional<WaitlistEntry> findByClientIdAndClassScheduleIdAndStatusIn(
            Long clientProfileId, Long classScheduleId, List<WaitlistStatus> statuses);

    List<WaitlistEntry> findByAvailabilitySlotIdAndStatus(Long availabilitySlotId, WaitlistStatus status);

    List<WaitlistEntry> findByClassScheduleIdAndStatus(Long classScheduleId, WaitlistStatus status);

    List<WaitlistEntry> findByStatusAndOfferExpiresAtBefore(WaitlistStatus status, LocalDateTime cutoff);
}
