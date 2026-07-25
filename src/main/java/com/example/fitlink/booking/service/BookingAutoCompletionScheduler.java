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

    @Scheduled(fixedRate = 5 * 60 * 1000)
    public void autoCompleteOverdueBookings() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(GRACE_PERIOD_MINUTES);
        for (Booking booking : bookingRepository.findByStatusAndScheduledEndBefore(BookingStatus.CONFIRMED, cutoff)) {
            bookingService.completeBooking(booking.getId(), "SYSTEM");
            log.info("Auto-completed booking {} (scheduledEnd {})", booking.getId(), booking.getScheduledEnd());
        }
    }
}
