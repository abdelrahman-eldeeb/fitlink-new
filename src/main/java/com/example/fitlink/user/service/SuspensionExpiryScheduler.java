package com.example.fitlink.user.service;

import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** US-35a — a temporary suspension (suspendedUntil set) should lift itself
 *  once that time passes, instead of requiring an admin to remember to. */
@Component
@RequiredArgsConstructor
@Slf4j
public class SuspensionExpiryScheduler {

    private final UserRepository userRepository;
    private final com.example.fitlink.common.scheduling.SchedulerLock schedulerLock;
    private final SuspensionCascadeService suspensionCascadeService;
    private final com.example.fitlink.appeal.repository.AppealRepository appealRepository;

    @Scheduled(fixedRate = 5 * 60 * 1000)
    @Transactional
    public void reactivateExpiredSuspensions() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("suspension-expiry", () -> {
            LocalDateTime now = LocalDateTime.now();
            for (User user : userRepository.findByStatusAndSuspendedUntilBefore(UserStatus.SUSPENDED, now)) {
                user.setStatus(UserStatus.ACTIVE);
                user.setSuspensionReason(null);
                user.setSuspendedUntil(null);
                user.setSuspendedAt(null);
                user.setAutoSuspended(false);
                user.setReportCount(0);
                userRepository.save(user);
                // Served its time: an appeal still open has nothing left to decide.
                appealRepository.closePendingForUser(user.getId(), now);
                // Everything the suspension took that can come back does, as
                // when an admin lifts it (hiring, classes; coaches told).
                suspensionCascadeService.onReinstated(user);
                log.info("Auto-reactivated user {} (suspension expired)", user.getId());
            }
        });
    }
}
