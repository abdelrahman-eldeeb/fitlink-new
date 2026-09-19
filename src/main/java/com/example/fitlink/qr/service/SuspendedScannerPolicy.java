package com.example.fitlink.qr.service;

import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrPurpose;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.repository.SuspendedScannerRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * What the QR scanner does for a suspended coach or gym (owner decisions
 * 2026-09-19 and 2026-09-20).
 *
 * <p>Suspension takes everything else away from them (SuspendedAccountAccess),
 * but a client who already paid for a package or membership should still be
 * able to use it, so the scanner stays — for exactly that:
 * <ul>
 *   <li>a suspended coach redeems passes for their own live packages, and the
 *       session codes of package sessions booked with them (those bookings are
 *       kept when the coach is suspended; SuspensionCascadeService);</li>
 *   <li>a suspended gym redeems entry passes for its own live memberships, and
 *       the same two package codes for the coaches on its books — the
 *       affiliation QrCredentialService already lets a gym scan for;</li>
 *   <li>class codes, one-off session codes and anything else are refused;</li>
 *   <li>with none of those clients at all, the scanner is off and every scan
 *       is refused unread.</li>
 * </ul>
 * "Live" is SuspendedScannerRepository's, so the account-status screen and the
 * scanner agree about whether it is on. What the scan then does is unchanged:
 * the client's points are the client's, and the money is paid per the usual
 * split — only a suspended payee's share waits (QrPayoutService.PAYEE_SUSPENDED),
 * so a coach in good standing whose package a suspended gym scanned is paid.
 *
 * <p>For accounts that are not suspended this is never asked.
 */
@Service
@RequiredArgsConstructor
public class SuspendedScannerPolicy {

    private final SuspendedScannerRepository repository;
    private final QrCredentialRepository credentialRepository;

    /** Whether this suspended account has any client the scanner can still serve. */
    @Transactional(readOnly = true)
    public boolean scannerEnabled(User scanner) {
        if (scanner == null) return false;
        LocalDateTime now = LocalDateTime.now();
        return switch (scanner.getRole()) {
            case COACH -> repository.livePackages(scanner.getId(), now) > 0
                    || repository.packageBookings(scanner.getId(), now) > 0;
            case GYM_MANAGER -> repository.liveMemberships(scanner.getId(), now) > 0
                    || repository.liveGymPackages(scanner.getId(), now) > 0
                    || repository.gymPackageBookings(scanner.getId(), now) > 0;
            default -> false;
        };
    }

    /**
     * Whether this credential is one this suspended scanner may redeem: a
     * package pass for a live package, or the code of a package session booked,
     * with the coach (or, for a gym, a coach on its books); or, for a gym, an
     * entry pass for one of its live memberships. Reloaded here because the
     * credential's associations are lazy and the caller has no session.
     */
    @Transactional(readOnly = true)
    public boolean passAllowed(Long credentialId, User scanner) {
        if (scanner == null) return false;
        QrCredential credential = credentialRepository.findById(credentialId).orElse(null);
        if (credential == null) return false;
        LocalDateTime now = LocalDateTime.now();
        Long user = scanner.getId();
        boolean gym = scanner.getRole() == UserRole.GYM_MANAGER;
        if (!gym && scanner.getRole() != UserRole.COACH) return false;
        return switch (credential.getPurpose()) {
            case PACKAGE -> credential.getClientPackage() != null && (gym
                    ? repository.liveGymPackage(user, credential.getClientPackage().getId(), now) > 0
                    : repository.livePackage(user, credential.getClientPackage().getId(), now) > 0);
            case SESSION -> credential.getBooking() != null && (gym
                    ? repository.gymPackageBooking(user, credential.getBooking().getId(), now) > 0
                    : repository.packageBooking(user, credential.getBooking().getId(), now) > 0);
            case MEMBERSHIP -> gym && credential.getClientMembership() != null
                    && repository.liveMembership(user, credential.getClientMembership().getId(), now) > 0;
            case CLASS -> false;
        };
    }
}
