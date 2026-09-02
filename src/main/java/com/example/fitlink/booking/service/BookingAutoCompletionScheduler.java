package com.example.fitlink.booking.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * A session that nobody marks complete shouldn't block the client's rating
 * forever — if a booking is still CONFIRMED 30 minutes after its scheduled
 * end, the system completes it on the coach's behalf.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BookingAutoCompletionScheduler {

    private static final int GRACE_PERIOD_MINUTES = 30;

    private final BookingRepository bookingRepository;
    private final BookingService    bookingService;
    private final com.example.fitlink.common.scheduling.SchedulerLock schedulerLock;

    @Scheduled(fixedRate = 5 * 60 * 1000)
    public void autoCompleteOverdueBookings() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("booking-auto-completion", () -> {
            LocalDateTime cutoff = LocalDateTime.now().minusMinutes(GRACE_PERIOD_MINUTES);
            for (Booking booking : bookingRepository.findByStatusAndScheduledEndBefore(BookingStatus.CONFIRMED, cutoff)) {
                // Per booking, so one that cannot be completed — a status changed by
                // a concurrent request, a settlement that will not resolve — does
                // not abort the run and strand every booking behind it. Without
                // this the sweep re-selects the same overdue rows every five
                // minutes and dies on the same one every time, so auto-completion
                // stops for EVERYBODY and the only symptom is a stack trace on a
                // timer. completeBooking opens its own transaction, so a failure
                // rolls back only that booking.
                //
                // ClassAttendanceAutoCompletionScheduler has had this guard, and
                // this comment, since it was written. This is the same lesson
                // applied to the other half of the pair.
                try {
                    bookingService.completeBooking(booking.getId(), "SYSTEM");
                    log.info("Auto-completed booking {} (scheduledEnd {})", booking.getId(), booking.getScheduledEnd());
                } catch (RuntimeException ex) {
                    log.warn("Could not auto-complete booking {}: {}", booking.getId(), ex.getMessage());
                }
            }
        });
    }
}
