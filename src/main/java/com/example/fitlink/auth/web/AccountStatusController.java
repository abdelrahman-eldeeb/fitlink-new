package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.qr.service.SuspendedScannerPolicy;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * "My account status" — what the restricted screen of a suspended client, coach
 * or gym is drawn from (owner decisions 2026-09-19 and 2026-09-20).
 *
 * <p>One of the few calls a suspended session may make
 * (SuspendedAccountAccess), and about the caller only: no id in the path. It
 * answers for any account, so the app need not know in advance which kind it
 * is asking for.
 */
@RestController
@RequiredArgsConstructor
public class AccountStatusController {

    private final UserRepository userRepository;
    private final SuspendedScannerPolicy suspendedScannerPolicy;

    /**
     * @param suspendedAt    when the suspension began; null when not suspended, and
     *                       on suspensions older than phase_bn
     * @param suspendedUntil null while suspended indefinitely, and when not suspended
     * @param reason         why — an admin's stated reason, or the automatic one
     *                       after too many reports; what an appeal answers
     * @param scannerEnabled whether the QR scanner will redeem anything for this
     *                       account: always for a coach or gym in good standing,
     *                       and for a suspended one only while a client still has
     *                       a live package (coach) or membership (gym)
     */
    public record AccountStatusResponse(boolean suspended, String suspendedAt, String suspendedUntil,
                                        String reason, boolean scannerEnabled) {}

    @GetMapping("/api/auth/account-status")
    @Transactional(readOnly = true)
    public ResponseEntity<AccountStatusResponse> status(@AuthenticationPrincipal AuthenticatedUser me) {
        User user = userRepository.findById(me.userId()).orElseThrow();
        boolean staff = user.getRole() == UserRole.COACH || user.getRole() == UserRole.GYM_MANAGER;
        if (!me.suspended()) {
            return ResponseEntity.ok(new AccountStatusResponse(false, null, null, null, staff));
        }
        return ResponseEntity.ok(new AccountStatusResponse(true,
                user.getSuspendedAt() == null ? null : user.getSuspendedAt().toString(),
                user.getSuspendedUntil() == null ? null : user.getSuspendedUntil().toString(),
                user.getSuspensionReason(),
                staff && suspendedScannerPolicy.scannerEnabled(user)));
    }
}
