package com.example.fitlink.payment.service;

import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.platform.model.PlatformAccount;
import com.example.fitlink.platform.repository.PlatformAccountRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Where the money actually lands: a paid session, package, class place or
 * membership is pushed into the earner's My Credit balance rather than sitting
 * only as a {@code payments} row nobody can spend.
 *
 * Timing is not decided here — it is decided by whoever calls in. A VISA (or
 * credit) purchase settles as it is made, so the credit moves immediately; a
 * cash one only moves when the coach or gym confirms the notes were handed
 * over, which is the same moment the payment row is written. Both paths funnel
 * through {@link PaymentServiceImpl}'s record methods, so "paid" and "credited"
 * can never drift apart.
 *
 * Who earns what follows the split already stored on the payment:
 * <ul>
 *   <li>Sessions and packages are the coach's to sell — an independent coach
 *       takes 100%, an affiliated one takes their share and the gym takes its
 *       agreed cut (60/40, say) into the gym's own balance.</li>
 *   <li>Classes run the other way: the class is the gym's, so the coach gets
 *       their agreed share and the gym keeps the remainder — but both sides
 *       still land in the two balances.</li>
 *   <li>A membership is entirely the gym's; no coach is involved.</li>
 * </ul>
 *
 * The balance is a signed ledger (see PenaltyServiceImpl), so a reversal is a
 * plain subtraction — a refunded earning can push a coach or gym back into the
 * negative they would have been in had the money never arrived.
 */
@Service
@RequiredArgsConstructor
public class EarningsCreditService {

    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final PlatformAccountRepository platformAccountRepository;
    private final CreditNotifier creditNotifier;

    /** Adds an earning to the coach's balance. No-op for a nil/zero amount —
     *  an independent coach's class share, a free session, a prepaid booking. */
    public void creditCoach(CoachProfile coach, BigDecimal amount, String reason) {
        if (coach == null || isNothing(amount)) return;
        coach.setCreditBalance(coach.getCreditBalance().add(amount));
        coachProfileRepository.save(coach);
        creditNotifier.credited(coach.getUser().getId(), amount, reason);
    }

    /** Adds an earning to the gym's balance. No-op when the coach was
     *  independent (no gym to pay) or the cut worked out to nothing. */
    public void creditGym(Gym gym, BigDecimal amount, String reason) {
        if (gym == null || isNothing(amount)) return;
        gym.setCreditBalance(gym.getCreditBalance().add(amount));
        gymRepository.save(gym);
        creditNotifier.credited(gym.getManager().getId(), amount, reason);
    }

    /** Takes an earning back out when the client is refunded. */
    public void debitCoach(CoachProfile coach, BigDecimal amount, String reason) {
        if (coach == null || isNothing(amount)) return;
        coach.setCreditBalance(coach.getCreditBalance().subtract(amount));
        coachProfileRepository.save(coach);
        creditNotifier.debited(coach.getUser().getId(), amount, reason);
    }

    /** Takes a gym's cut back out when the client is refunded. */
    public void debitGym(Gym gym, BigDecimal amount, String reason) {
        if (gym == null || isNothing(amount)) return;
        gym.setCreditBalance(gym.getCreditBalance().subtract(amount));
        gymRepository.save(gym);
        creditNotifier.debited(gym.getManager().getId(), amount, reason);
    }

    /**
     * Money into the platform's holding account — a card payment that has been
     * taken but not yet earned.
     *
     * <p>No notification: there is no person on the other end of this balance,
     * and an admin does not want a push for every booking in the system. The
     * admin dashboard reads the balance instead.
     */
    public void creditPlatform(BigDecimal amount, String reason) {
        if (isNothing(amount)) return;
        movePlatform(amount);
    }

    /** Money out of the holding account, on its way to whoever earned it. */
    public void debitPlatform(BigDecimal amount, String reason) {
        if (isNothing(amount)) return;
        movePlatform(amount.negate());
    }

    /**
     * Both directions go through one locked read-modify-write.
     *
     * <p>{@code lockSingleton} takes a row lock, so concurrent settlements
     * queue rather than racing. Without it the balance is a lost-update waiting
     * to happen — see the repository.
     */
    private void movePlatform(BigDecimal delta) {
        PlatformAccount account = platformAccountRepository.lockSingleton()
                .orElseThrow(() -> new IllegalStateException(
                        "platform_account row is missing — run src/main/resources/db/phase_ai_qr_credentials.sql."));
        account.setCreditBalance(account.getCreditBalance().add(delta));
        account.setUpdatedAt(java.time.LocalDateTime.now());
        platformAccountRepository.save(account);
    }

    private boolean isNothing(BigDecimal amount) {
        return amount == null || amount.compareTo(BigDecimal.ZERO) == 0;
    }
}
