package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test 4 — two bookings racing for one seat.
 *
 * <p>This is the one guarantee that had never been verified in any form, and it
 * is the one that turned out not to hold. Two cases, defended by two different
 * things:
 *
 * <ul>
 *   <li><b>Same client, twice.</b> {@code uq_bookings_slot_client} — a partial
 *       unique index over {@code (availability_slot_id, client_profile_id)}
 *       where the status is not CANCELLED. This one held.</li>
 *   <li><b>Two clients, one seat.</b> Nothing. {@code SlotCapacityService.isFull}
 *       counts live bookings against {@code max_clients} and no constraint can
 *       express "at most N rows", so both clients counted the seat free and
 *       both took it. <b>This test failed when it was first written</b> — two
 *       bookings on a one-seat slot — and the fix is the
 *       {@code PESSIMISTIC_WRITE} read in
 *       {@code AvailabilitySlotRepository.findByIdForUpdate}, taken at the top
 *       of {@code createBooking} and of the reschedule proposal path, which is
 *       the other place a seat gets reserved.</li>
 * </ul>
 *
 * <p><b>Verified able to fail</b>, and the order matters, because the two
 * defences now overlap:
 * <ul>
 *   <li>Put {@code findById} back in {@code createBooking} and
 *       {@code twoClientsCannotShareOneSeat} fails immediately — 2 bookings on
 *       1 seat.</li>
 *   <li>{@code oneClientCannotTakeTheSameSeatTwice} needs <em>both</em> undone.
 *       Dropping {@code uq_bookings_slot_client} alone is not enough any more:
 *       the row lock serialises the two threads, so the second one's
 *       {@code existsLiveBySlotIdAndClientId} check — which used to be a
 *       read-then-write both threads sailed through — now sees the first
 *       booking and refuses. Checked: with the lock in and the index dropped it
 *       still passes; with both gone, both inserts land. The index is a
 *       backstop now rather than the only thing holding the line, which is a
 *       better place for it to be.</li>
 * </ul>
 */
class BookingSlotConcurrencyIT extends IntegrationTestBase {

    @Autowired private BookingService bookingService;
    @Autowired private BookingRepository bookingRepository;

    @Test
    @DisplayName("one client booking the same slot twice at once gets exactly one booking")
    void oneClientCannotTakeTheSameSeatTwice() {
        Long coachId = fixtures.coach();
        Long clientId = fixtures.client();
        Long slotId = fixtures.slot(coachId, 1);

        List<Attempt<BookingResponse>> attempts =
                race(2, () -> inTransaction(() -> bookingService.createBooking(request(clientId, slotId))));

        assertThat(successes(attempts))
                .as("exactly one insert gets through — the slot lock refuses the second, "
                    + "and uq_bookings_slot_client refuses it again if it ever gets that far")
                .isEqualTo(1);
        assertThat(liveBookingsOn(slotId)).isEqualTo(1);
    }

    /**
     * A slot seats {@code max_clients} people, and this is the assertion that
     * says so under load. It did not, until this test said so.
     */
    @Test
    @DisplayName("a one-seat slot cannot be booked by two clients at once")
    void twoClientsCannotShareOneSeat() {
        Long coachId = fixtures.coach();
        Long slotId = fixtures.slot(coachId, 1);
        Long firstClient = fixtures.client();
        Long secondClient = fixtures.client();

        java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
        List<Attempt<BookingResponse>> attempts = race(2, () -> {
            Long clientId = turn.getAndIncrement() == 0 ? firstClient : secondClient;
            return inTransaction(() -> bookingService.createBooking(request(clientId, slotId)));
        });

        assertThat(liveBookingsOn(slotId))
                .as("max_clients is 1, so one of the two has to be turned away")
                .isEqualTo(1);
        assertThat(successes(attempts)).isEqualTo(1);
    }

    private long liveBookingsOn(Long slotId) {
        return bookingRepository.findAll().stream()
                .filter(b -> b.getAvailabilitySlot().getId().equals(slotId))
                .filter(b -> b.getStatus() != BookingStatus.CANCELLED)
                .count();
    }

    /**
     * Cash, so the booking under test drags no payment or escrow in with it.
     *
     * <p>No price: the field is an estimate the server checks against its own
     * resolved figure, and these tests have no opinion about money. Sending one
     * that disagreed with the coach's configured price would fail the booking
     * for a reason that has nothing to do with seats.
     */
    private static CreateBookingRequest request(Long clientProfileId, Long slotId) {
        return new CreateBookingRequest(clientProfileId, slotId, "INDIVIDUAL", null,
                null, null, null, false, false, "CASH");
    }
}
