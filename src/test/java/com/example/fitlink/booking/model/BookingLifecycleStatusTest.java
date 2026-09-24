package com.example.fitlink.booking.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static com.example.fitlink.booking.model.BookingLifecycleStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The state machine as the server derives it. Times are pinned rather than
 * read off the clock: "18:00 to 19:30" below is the owner's own example.
 */
class BookingLifecycleStatusTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 10, 1, 18, 0);
    private static final LocalDateTime END = START.plusMinutes(90);

    private static Booking booking(BookingStatus status, LocalDateTime attendedAt) {
        return Booking.builder().status(status).scheduledStart(START).scheduledEnd(END)
                .attendedAt(attendedAt).build();
    }

    @Test
    @DisplayName("1 — before the start time a live booking is UPCOMING")
    void upcoming() {
        assertThat(of(booking(BookingStatus.CONFIRMED, null), START.minusMinutes(1))).isEqualTo(UPCOMING);
    }

    @Test
    @DisplayName("2/3 — at the start time it is ACTIVE, with no scan and no coach action")
    void activeAtStart() {
        assertThat(of(booking(BookingStatus.CONFIRMED, null), START)).isEqualTo(ACTIVE);
        assertThat(of(booking(BookingStatus.CONFIRMED, null), START.plusMinutes(30))).isEqualTo(ACTIVE);
    }

    @Test
    @DisplayName("4 — a scan makes it ATTENDED; one before the start skips ACTIVE")
    void attended() {
        assertThat(of(booking(BookingStatus.CONFIRMED, START.plusMinutes(17)), START.plusMinutes(17)))
                .isEqualTo(ATTENDED);
        assertThat(of(booking(BookingStatus.CONFIRMED, START.minusMinutes(10)), START.minusMinutes(5)))
                .isEqualTo(ATTENDED);
    }

    @Test
    @DisplayName("5/6 — ATTENDED stays ATTENDED long after the end time; only the coach completes")
    void endTimeDoesNotComplete() {
        Booking attended = booking(BookingStatus.CONFIRMED, START.plusMinutes(10));
        assertThat(of(attended, END)).isEqualTo(ATTENDED);
        assertThat(of(attended, END.plusDays(30))).isEqualTo(ATTENDED);
        // And an unscanned session stays ACTIVE — it is not completed either.
        assertThat(of(booking(BookingStatus.CONFIRMED, null), END.plusDays(30))).isEqualTo(ACTIVE);
    }

    @Test
    @DisplayName("7 — COMPLETED is what is stored, at any time")
    void completed() {
        assertThat(of(booking(BookingStatus.COMPLETED, START.plusMinutes(10)), START.minusDays(1))).isEqualTo(COMPLETED);
    }

    @Test
    @DisplayName("10/11 — CANCELLED and NO_SHOW never move, whatever the clock or a scan time says")
    void terminalStatesHold() {
        for (LocalDateTime now : new LocalDateTime[]{START.minusDays(1), START, END, END.plusDays(365)}) {
            assertThat(of(booking(BookingStatus.CANCELLED, null), now)).isEqualTo(CANCELLED);
            assertThat(of(booking(BookingStatus.CANCELLED, START), now)).isEqualTo(CANCELLED);
            assertThat(of(booking(BookingStatus.NO_SHOW, null), now)).isEqualTo(NO_SHOW);
        }
    }

    @Test
    @DisplayName("only UPCOMING, ACTIVE and ATTENDED are live — Upcoming for a client, coach or gym")
    void live() {
        assertThat(UPCOMING.isLive()).isTrue();
        assertThat(ACTIVE.isLive()).isTrue();
        assertThat(ATTENDED.isLive()).isTrue();
        assertThat(COMPLETED.isLive()).isFalse();
        assertThat(CANCELLED.isLive()).isFalse();
        assertThat(NO_SHOW.isLive()).isFalse();
    }
}
