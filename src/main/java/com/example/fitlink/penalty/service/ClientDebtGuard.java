package com.example.fitlink.penalty.service;

import com.example.fitlink.common.exception.OutstandingDebtException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Unpaid money blocks the client (owner rule 2026-09-18, round 2): until it is
 * paid off they can book nothing, buy nothing and redeem nothing.
 *
 * <h2>What counts as debt</h2>
 * A negative client credit balance, and nothing else. Only a penalty charge
 * (PenaltyServiceImpl.applyCharge) makes one, in two cases:
 * <ul>
 *   <li>cash that never arrived — the coach or gym marked a cash session or
 *       class place unpaid after it ended; charged in full;</li>
 *   <li>a cash session or class place cancelled inside two hours — half its
 *       price. A card or credit one is refunded half instead, so it never
 *       creates debt.</li>
 * </ul>
 * A cash booking still waiting to be paid is not debt: nothing is owed until
 * the session has happened and the money did not turn up.
 *
 * <h2>How it clears</h2>
 * Paying on My Credit (PenaltyService.payOff), admin approving the client's
 * appeal against the charge — the "viable excuse" route, PenaltyAppealService —
 * or any credit landing on top of it (a refund). A pending appeal does not
 * clear it: the charge stands until admin decides.
 *
 * <p>One guard, called at the top of every entry point that books, buys or
 * redeems: booking a session (a package or membership one included),
 * registering for a class, buying a package or a membership, joining a
 * waitlist, a client-proposed reschedule, redeeming a loyalty perk, and a promo
 * code (as a refusal reason).
 *
 * <p>Nor can the client use what they already paid for (owner rule
 * 2026-09-19): no membership or package pass is drawn and no session or class
 * code's image is served, the list of passes itself is refused
 * (QrHolderController), the in-app scanner refuses their codes as
 * {@code CLIENT_IN_DEBT} (QrVerificationService), and a coach's proposed new
 * time cannot be accepted (RescheduleServiceImpl.approve).
 *
 * <p>Other reads, cancelling, declining a reschedule, disputes, appeals and paying
 * the debt are deliberately not guarded.
 *
 * <p>Callers that lock the client row (booking, packages, memberships) call
 * this after taking the lock, so it reads the locked row.
 */
@Component
@RequiredArgsConstructor
public class ClientDebtGuard {

    private final ClientProfileRepository clientProfileRepository;

    /** What the client owes; zero when their balance is not negative. */
    public BigDecimal amountOwed(Long clientProfileId) {
        BigDecimal balance = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId))
                .getCreditBalance();
        return balance != null && balance.signum() < 0 ? balance.negate() : BigDecimal.ZERO;
    }

    public void requireNoDebt(Long clientProfileId) {
        BigDecimal owed = amountOwed(clientProfileId);
        if (owed.signum() > 0) throw new OutstandingDebtException(owed);
    }

    /** The same, for the account behind a QR code, which knows its holder as a
     *  user. Nothing for a user with no client profile — only clients owe. */
    public void requireNoDebtForUser(Long userId) {
        clientProfileRepository.findByUserId(userId).ifPresent(c -> requireNoDebt(c.getId()));
    }

    /** Whether the client behind this user account owes anything. */
    public boolean userOwes(Long userId) {
        return clientProfileRepository.findByUserId(userId)
                .map(c -> c.getCreditBalance() != null && c.getCreditBalance().signum() < 0)
                .orElse(false);
    }
}
