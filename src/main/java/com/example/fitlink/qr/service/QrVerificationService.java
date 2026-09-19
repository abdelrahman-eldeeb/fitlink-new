package com.example.fitlink.qr.service;

import com.example.fitlink.qr.dto.QrDtos.VerifyResponse;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrScanOutcome;
import com.example.fitlink.qr.service.QrCredentialService.Verification;
import com.example.fitlink.qr.service.QrSettlementService.LostRaceException;
import com.example.fitlink.qr.service.QrSettlementService.SettlementResult;
import com.example.fitlink.common.util.SuspensionGate;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The one entry point a scan goes through, start to finish.
 *
 * <p>Order matters and is the order the checks are cheapest and least
 * informative in: refuse over-quota callers before touching anything, reject
 * forgeries on arithmetic, then look the credential up, then check its state,
 * then check who is asking. Only after all of that does anything move.
 *
 * <p>Every path ends in an audit row, including the ones that failed and the
 * ones where the token meant nothing. That is not bookkeeping — a run of
 * refusals from one address is the only visible symptom of somebody working
 * through guesses, and it exists only if the refusals were written down.
 */
@Service
@RequiredArgsConstructor
public class QrVerificationService {

    private final QrCredentialService credentialService;
    private final QrSettlementService settlementService;
    private final QrRateLimiter rateLimiter;
    private final QrAuditService auditService;
    private final UserRepository userRepository;
    private final QrTokenService tokenService;
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;
    private final SuspendedScannerPolicy suspendedScannerPolicy;

    /**
     * @param scanned what the in-app camera read: a {@link QrPayload}. Anything
     *                else — a bare token, a URL, a menu QR — is refused as
     *                INVALID, rate-limited and audited like any other guess.
     */
    public VerifyResponse verifyAndSettle(String scanned, Long scannerUserId,
                                          String clientIp, String userAgent) {
        // Hashed purely so the rate-limit bucket is keyed by something that is
        // not itself a live credential sitting in a heap-resident map. Keyed on
        // the scanned text rather than the token inside it, so a malformed
        // payload still has a bucket.
        String bucketKey = scanned == null ? null : tokenService.hash(scanned);
        if (rateLimiter.isLimited(bucketKey, scannerUserId, clientIp)) {
            auditService.record(null, QrScanOutcome.RATE_LIMITED, scannerUserId, clientIp,
                    userAgent, "Rate limit exceeded before verification");
            return VerifyResponse.refused("TOO_MANY_ATTEMPTS",
                    "Too many attempts. Wait a moment and try again.");
        }

        // A suspended coach or gym keeps the scanner only for their clients'
        // live packages or memberships (owner decision 2026-09-19). With none,
        // it is off: refused before anything is read, so it is not a guess and
        // does not count towards the lockout.
        User scanner = scannerUserId == null ? null
                : userRepository.findById(scannerUserId).orElse(null);
        boolean suspendedScanner = SuspensionGate.isSuspended(scanner);
        if (suspendedScanner && !suspendedScannerPolicy.scannerEnabled(scanner)) {
            auditService.record(null, QrScanOutcome.SCANNER_SUSPENDED, scannerUserId, clientIp, userAgent,
                    "Scanner suspended with no live package or membership clients");
            return VerifyResponse.refused("SCANNER_DISABLED",
                    "Your account is suspended and none of your clients has an active package or "
                    + "membership, so the scanner is off.");
        }

        String token = QrPayload.tokenFrom(scanned);
        if (token == null) {
            rateLimiter.recordFailure(scannerUserId, clientIp);
            auditService.record(null, QrScanOutcome.INVALID, scannerUserId, clientIp, userAgent,
                    "Not a FitLink redemption payload");
            return refusalFor(QrScanOutcome.INVALID);
        }

        Verification verification = credentialService.verify(token, scannerUserId);
        if (verification.outcome() != QrScanOutcome.VALID) {
            // Only the refusals a guess or the wrong desk produces count towards
            // the lockout. EXPIRED and ALREADY_USED need a real token, and a
            // client with a stale screen causes them honestly.
            if (verification.outcome() == QrScanOutcome.INVALID
                    || verification.outcome() == QrScanOutcome.REVOKED
                    || verification.outcome() == QrScanOutcome.NOT_AUTHORIZED) {
                rateLimiter.recordFailure(scannerUserId, clientIp);
            }
            auditService.record(verification.credential(), verification.outcome(), scannerUserId,
                    clientIp, userAgent, verification.detail());
            return refusalFor(verification.outcome());
        }

        // A client who owes FitLink money uses nothing they hold until it is
        // paid (owner rule 2026-09-19) — membership entry, a package visit, a
        // booked session or class place alike. Asked only now, after the code
        // proved real and the scanner proved a party, so nobody else learns the
        // client is in debt. Not counted towards the lockout, and the code is
        // left live: it works again the moment the debt is cleared.
        QrCredential presented = verification.credential();

        // Suspended: a real code, for this scanner — but only an existing
        // package (its pass, or a session booked from it) or, for a gym, a
        // membership pass is served (SuspendedScannerPolicy). Anything else is
        // refused and left live for when they are reinstated; not counted
        // towards the lockout, since the code was genuine and theirs.
        if (suspendedScanner && !suspendedScannerPolicy.passAllowed(presented.getId(), scanner)) {
            auditService.record(presented, QrScanOutcome.SCANNER_SUSPENDED, scannerUserId, clientIp,
                    userAgent, "Scanner suspended: only existing package or membership passes");
            return refusalFor(QrScanOutcome.SCANNER_SUSPENDED);
        }

        if (presented.getSubject() != null && clientDebtGuard.userOwes(presented.getSubject().getId())) {
            auditService.record(presented, QrScanOutcome.CLIENT_IN_DEBT, scannerUserId, clientIp,
                    userAgent, "Holder has an unpaid balance");
            return refusalFor(QrScanOutcome.CLIENT_IN_DEBT);
        }

        // Consumption and settlement share one transaction: if the money cannot
        // move, the credential is not spent, and the client is not left holding
        // a dead code for something that never happened.
        SettlementResult settled;
        try {
            settled = settlementService.consumeAndSettle(verification.credential().getId(), scanner);
        } catch (LostRaceException e) {
            // Another scan of the same code got there first. It is genuinely
            // already used by the time this one asks, so that is what it is
            // told — and the flag on that outcome is what surfaces a replay.
            auditService.record(verification.credential(), QrScanOutcome.ALREADY_USED, scannerUserId,
                    clientIp, userAgent, "Lost the optimistic-lock race on consume");
            return refusalFor(QrScanOutcome.ALREADY_USED);
        } catch (RuntimeException e) {
            // Fail closed. Something went wrong settling; the transaction rolled
            // back, so the credential is still live and can be scanned again.
            // The scanner is told nothing about what broke.
            auditService.record(verification.credential(), QrScanOutcome.INVALID, scannerUserId,
                    clientIp, userAgent, "Settlement failed: " + e.getClass().getSimpleName());
            return VerifyResponse.refused("INVALID", "This QR code could not be verified.");
        }

        QrCredential credential = verification.credential();
        auditService.record(credential, QrScanOutcome.VALID, scannerUserId, clientIp, userAgent, null);

        return new VerifyResponse("VALID", settled.headline(),
                // The minimum the person holding the scanner needs to act on:
                // who is in front of them, and what for. No contact details, no
                // ids, no balances. Taken off the settlement result rather than
                // the entity: the credential's associations are lazy and there
                // is no session out here.
                settled.subjectName(),
                credential.getPurpose().name(),
                settled.settled() == null ? BigDecimal.ZERO : settled.settled(),
                settled.pointsNote(),
                LocalDateTime.now().toString());
    }

    /**
     * Writes down a scan attempt by an account that holds no scanner — a client
     * or an administrator. Nothing is looked up and the payload is not read:
     * the answer is the same whatever was scanned.
     */
    public void refuseScannerRole(Long userId, UserRole role, String clientIp, String userAgent) {
        auditService.record(null, QrScanOutcome.NOT_AUTHORIZED, userId, clientIp, userAgent,
                "Scanner access refused to role " + role);
    }

    /**
     * What each internal outcome looks like from outside.
     *
     * <p>REVOKED and INVALID collapse into one message on purpose: telling
     * somebody their token is "revoked" confirms it was real, which is a fact
     * worth having if you are testing stolen codes.
     */
    private VerifyResponse refusalFor(QrScanOutcome outcome) {
        return switch (outcome) {
            case EXPIRED        -> VerifyResponse.refused("EXPIRED", "QR CODE EXPIRED");
            case ALREADY_USED   -> VerifyResponse.refused("ALREADY_USED", "QR CODE ALREADY USED");
            case NOT_AUTHORIZED -> VerifyResponse.refused("NOT_AUTHORIZED", "QR CODE NOT AUTHORIZED");
            case RATE_LIMITED   -> VerifyResponse.refused("TOO_MANY_ATTEMPTS",
                                        "Too many attempts. Wait a moment and try again.");
            case CLIENT_IN_DEBT -> VerifyResponse.refused("CLIENT_IN_DEBT",
                                        "This client owes FitLink money. They need to pay it in the app "
                                        + "before this code can be used.");
            case SCANNER_SUSPENDED -> VerifyResponse.refused("SUSPENDED_PASSES_ONLY",
                                        "Your account is suspended. You can only scan passes for your "
                                        + "clients' existing packages or memberships.");
            default             -> VerifyResponse.refused("INVALID", "INVALID QR CODE");
        };
    }
}
