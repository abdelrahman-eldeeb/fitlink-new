package com.example.fitlink.reschedule.repository;

import com.example.fitlink.reschedule.model.RescheduleRequest;
import com.example.fitlink.reschedule.model.RescheduleStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RescheduleRequestRepository extends JpaRepository<RescheduleRequest, Long> {

    Optional<RescheduleRequest> findByBookingIdAndStatus(Long bookingId, RescheduleStatus status);

    @Query("SELECT r FROM RescheduleRequest r WHERE r.booking.id = :bookingId ORDER BY r.createdAt DESC")
    List<RescheduleRequest> findByBookingId(@Param("bookingId") Long bookingId);

    /** A pending proposal holds a seat on the slot it points at, even though no
     *  Booking row references that slot yet — slot capacity has to count it. */
    @Query("""
            SELECT COUNT(r) FROM RescheduleRequest r
            WHERE r.proposedSlot.id = :slotId
              AND r.status          = 'PENDING'
            """)
    int countPendingByProposedSlotId(@Param("slotId") Long slotId);

    /** Batch form of countPendingByProposedSlotId. */
    @Query("""
            SELECT r.proposedSlot.id, COUNT(r) FROM RescheduleRequest r
            WHERE r.proposedSlot.id IN :slotIds
              AND r.status          = 'PENDING'
            GROUP BY r.proposedSlot.id
            """)
    List<Object[]> countPendingByProposedSlotIds(@Param("slotIds") Collection<Long> slotIds);

    /** How many times this session has actually been moved. Only approvals
     *  count — a rejected or withdrawn proposal didn't change anything. */
    @Query("""
            SELECT COUNT(r) FROM RescheduleRequest r
            WHERE r.booking.id = :bookingId AND r.status = 'APPROVED'
            """)
    long countApprovedForBooking(@Param("bookingId") Long bookingId);
}
