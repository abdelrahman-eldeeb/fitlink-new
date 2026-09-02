package com.example.fitlink.waitlist.service;

import com.example.fitlink.waitlist.model.WaitlistEntry;
import com.example.fitlink.waitlist.model.WaitlistStatus;
import com.example.fitlink.waitlist.repository.WaitlistEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** US-43b — an offered waitlist spot that nobody confirms within 30 minutes
 *  lapses on its own instead of staying claimable forever. */
@Component
@RequiredArgsConstructor
@Slf4j
public class WaitlistExpiryScheduler {

    private final WaitlistEntryRepository repo;
    private final com.example.fitlink.common.scheduling.SchedulerLock schedulerLock;

    @Scheduled(fixedRate = 5 * 60 * 1000)
    @Transactional
    public void expireLapsedOffers() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("waitlist-expiry", () -> {
            List<WaitlistEntry> lapsed = repo.findByStatusAndOfferExpiresAtBefore(
                    WaitlistStatus.OFFERED, LocalDateTime.now());
            if (lapsed.isEmpty()) return;
            lapsed.forEach(e -> e.setStatus(WaitlistStatus.EXPIRED));
            repo.saveAll(lapsed);
            log.info("Expired {} lapsed waitlist offer(s)", lapsed.size());
        });
    }
}
