package com.example.fitlink.booking.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Reminds a client 4 hours before a confirmed session.
 *
 * The window is "starting within the next 4 hours and not reminded yet"
 * rather than "starting in exactly 4 hours", so a restart or a delayed run
 * still sends the reminder instead of skipping it. reminderSentAt is what
 * keeps it to exactly one per booking.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BookingReminderScheduler {

    static final int REMINDER_HOURS_BEFORE = 4;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final BookingRepository    bookingRepository;
    private final NotificationService  notificationService;
    private final com.example.fitlink.common.scheduling.SchedulerLock schedulerLock;

    @Scheduled(fixedRate = 10 * 60 * 1000)
    @Transactional
    public void sendUpcomingSessionReminders() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("booking-reminders", () -> {
            LocalDateTime now = LocalDateTime.now();
            List<Booking> due = bookingRepository.findDueForReminder(
                    now, now.plusHours(REMINDER_HOURS_BEFORE));
            if (due.isEmpty()) return;

            for (Booking b : due) {
                notificationService.notify(b.getClient().getUser().getId(), "Session reminder",
                        "Your session with " + b.getCoach().getUser().getFullName() + " starts at "
                                + b.getScheduledStart().format(TIME) + " today.",
                    "booking.reminderClient", java.util.Map.of("coach", String.valueOf(b.getCoach().getUser().getFullName()), "time", b.getScheduledStart().format(TIME)));

                // The coach is the other half of the same appointment and was never
                // reminded of it — the one participant expected to be ready.
                notificationService.notify(b.getCoach().getUser().getId(), "Session reminder",
                        "Your session with " + b.getClient().getUser().getFullName() + " starts at "
                                + b.getScheduledStart().format(TIME) + " today.",
                    "booking.reminderCoach", java.util.Map.of("client", String.valueOf(b.getClient().getUser().getFullName()), "time", b.getScheduledStart().format(TIME)));
                b.setReminderSentAt(now);
            }
            bookingRepository.saveAll(due);
            log.info("Sent {} session reminder(s)", due.size());
        });
    }
}
