package com.example.fitlink.booking.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.scheduling.SchedulerLock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * One booking that cannot be completed must not strand the rest.
 *
 * <p>HANDOFF §0.2a 9. The sweep called {@code completeBooking} in a bare loop.
 * One booking that threw — a status changed by a concurrent request, a
 * settlement that would not resolve — aborted the run, and because the sweep
 * re-selects the same overdue rows every five minutes, it aborted at the same
 * row on every subsequent run. Auto-completion stopped for <b>every</b> booking
 * behind it, permanently, and the only symptom was a stack trace on a timer.
 *
 * <p>Its sibling {@code ClassAttendanceAutoCompletionScheduler} had the guard
 * from the day it was written, with a comment explaining exactly this. The
 * lesson was learned once and applied to one of the two files.
 *
 * <p>A unit test because the behaviour under test is control flow, not a
 * database primitive: what matters is that the loop continues, and a mock that
 * throws on demand says that better than a real failure that is hard to stage.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BookingAutoCompletionSchedulerTest {

    @Mock private BookingRepository bookingRepository;
    @Mock private BookingService bookingService;
    @Mock private SchedulerLock schedulerLock;
    @InjectMocks private BookingAutoCompletionScheduler scheduler;

    private Booking overdue(long id) {
        return Booking.builder().id(id)
                .status(BookingStatus.CONFIRMED)
                .scheduledEnd(LocalDateTime.now().minusHours(2))
                .build();
    }

    /** The lock is not what this test is about, so let the job through. */
    private void lockGrantsAccess() {
        doAnswer(inv -> {
            ((Runnable) inv.getArgument(1)).run();
            return true;
        }).when(schedulerLock).runExclusively(anyString(), any(Runnable.class));
    }

    @Test
    @DisplayName("a booking that cannot be completed does not stop the ones behind it")
    void oneFailureDoesNotStrandTheRest() {
        lockGrantsAccess();
        when(bookingRepository.findByStatusAndScheduledEndBefore(eq(BookingStatus.CONFIRMED), any()))
                .thenReturn(List.of(overdue(1L), overdue(2L), overdue(3L)));
        doThrow(new IllegalStateException("settlement unavailable"))
                .when(bookingService).completeBooking(1L, "SYSTEM");

        assertThatCode(() -> scheduler.autoCompleteOverdueBookings()).doesNotThrowAnyException();

        // The point of the whole test: 2 and 3 are reached despite 1 failing.
        verify(bookingService).completeBooking(1L, "SYSTEM");
        verify(bookingService).completeBooking(2L, "SYSTEM");
        verify(bookingService).completeBooking(3L, "SYSTEM");
    }

    @Test
    @DisplayName("nothing runs at all when another instance holds the lock")
    void skippedWhenAnotherInstanceHoldsTheLock() {
        when(schedulerLock.runExclusively(anyString(), any(Runnable.class))).thenReturn(false);

        scheduler.autoCompleteOverdueBookings();

        verify(bookingService, org.mockito.Mockito.never()).completeBooking(any(), anyString());
    }
}
