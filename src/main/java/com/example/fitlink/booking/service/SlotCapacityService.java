package com.example.fitlink.booking.service;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.reschedule.repository.RescheduleRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The one place that decides how full an availability slot is.
 *
 * A slot seats {@code max_clients} people. Two things take a seat: a live
 * booking, and a pending reschedule proposal (which reserves the slot before
 * any booking points at it). {@code is_booked} is not the source of truth for
 * either — it is the cached "no seats left" answer, kept in step here so the
 * waitlist, the gym's coach-reassignment lookup and the open-slot queries can
 * all keep reading a single boolean.
 */
@Service
@RequiredArgsConstructor
public class SlotCapacityService {

    private final BookingRepository            bookingRepository;
    private final RescheduleRequestRepository  rescheduleRequestRepository;
    private final AvailabilitySlotRepository   availabilitySlotRepository;

    /** Seats taken right now. */
    @Transactional(readOnly = true)
    public int seatsTaken(Long slotId) {
        return bookingRepository.countLiveBySlotId(slotId)
                + rescheduleRequestRepository.countPendingByProposedSlotId(slotId);
    }

    /**
     * Seats taken for a whole list of slots in two queries instead of two per
     * slot — a coach's four weeks of generated slots is a few hundred rows.
     * Slots with nothing on them are absent from the map, not zero.
     */
    @Transactional(readOnly = true)
    public Map<Long, Integer> seatsTakenBySlot(Collection<Long> slotIds) {
        if (slotIds.isEmpty()) return Map.of();
        Map<Long, Integer> taken = new HashMap<>();
        accumulate(taken, bookingRepository.countLiveBySlotIds(slotIds));
        accumulate(taken, rescheduleRequestRepository.countPendingByProposedSlotIds(slotIds));
        return taken;
    }

    private static void accumulate(Map<Long, Integer> into, List<Object[]> rows) {
        for (Object[] row : rows) {
            into.merge((Long) row[0], ((Number) row[1]).intValue(), Integer::sum);
        }
    }

    /** Seats left, floored at zero so an over-filled slot never reads negative. */
    @Transactional(readOnly = true)
    public int seatsLeft(AvailabilitySlot slot) {
        return Math.max(0, capacityOf(slot) - seatsTaken(slot.getId()));
    }

    @Transactional(readOnly = true)
    public boolean isFull(AvailabilitySlot slot) {
        return seatsTaken(slot.getId()) >= capacityOf(slot);
    }

    /**
     * Recomputes {@code is_booked} from the seats actually taken and saves it.
     *
     * Call this after anything that takes or gives back a seat, rather than
     * setting the flag at the call site — with capacity above 1 the answer is
     * no longer "true on book, false on cancel".
     */
    @Transactional
    public void refreshFullFlag(AvailabilitySlot slot) {
        boolean full = isFull(slot);
        if (!full == Boolean.TRUE.equals(slot.getIsBooked())) {
            slot.setIsBooked(full);
            availabilitySlotRepository.save(slot);
        }
    }

    /** Capacity, tolerating the null that pre-Phase-P rows could carry. */
    public int capacityOf(AvailabilitySlot slot) {
        return slot.getMaxClients() == null ? 1 : Math.max(1, slot.getMaxClients());
    }
}
