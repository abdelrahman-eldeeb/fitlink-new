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
 * What the QR scanner does for a suspended coach or gym (owner decision
 * 2026-09-19).
 *
 * <p>Suspension takes everything else away from them (SuspendedAccountAccess),
 * but a client who already paid for a package or membership should still be
 * able to use it, so the scanner stays — for exactly that:
 * <ul>
 *   <li>a suspended coach redeems passes for their own live packages;</li>
 *   <li>a suspended gym redeems entry passes for its own live memberships;</li>
 *   <li>session and class codes, a gym scanning its coaches' packages, and
 *       anything else are refused;</li>
 *   <li>with no live package (coach) or membership (gym) client at all, the
 *       scanner is off and every scan is refused unread.</li>
 * </ul>
 * "Live" is SuspendedScannerRepository's, so the account-status screen and the
 * scanner agree about whether it is on. What the scan then does is unchanged:
 * the client's points are the client's, and the money stays HELD, unsendable
 * while the payee is suspended (QrPayoutService.PAYEE_SUSPENDED).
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
            case COACH -> repository.livePackages(scanner.getId(), now) > 0;
            case GYM_MANAGER -> repository.liveMemberships(scanner.getId(), now) > 0;
            default -> false;
        };
    }

    /**
     * Whether this credential is a pass this suspended scanner may redeem: a
     * package pass for one of the coach's live packages, or an entry pass for
     * one of the gym's live memberships. Reloaded here because the credential's
     * associations are lazy and the caller has no session.
     */
    @Transactional(readOnly = true)
    public boolean passAllowed(Long credentialId, User scanner) {
        if (scanner == null) return false;
        QrCredential credential = credentialRepository.findById(credentialId).orElse(null);
        if (credential == null) return false;
        LocalDateTime now = LocalDateTime.now();
        if (scanner.getRole() == UserRole.COACH) {
            return credential.getPurpose() == QrPurpose.PACKAGE && credential.getClientPackage() != null
                    && repository.livePackage(scanner.getId(), credential.getClientPackage().getId(), now) > 0;
        }
        if (scanner.getRole() == UserRole.GYM_MANAGER) {
            return credential.getPurpose() == QrPurpose.MEMBERSHIP && credential.getClientMembership() != null
                    && repository.liveMembership(scanner.getId(), credential.getClientMembership().getId(), now) > 0;
        }
        return false;
    }
}
