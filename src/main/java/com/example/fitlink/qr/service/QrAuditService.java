package com.example.fitlink.qr.service;

import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrScanEvent;
import com.example.fitlink.qr.model.QrScanOutcome;
import com.example.fitlink.qr.repository.QrScanEventRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Writes the audit trail and decides what looks wrong.
 *
 * <p>Every attempt is recorded — the refusals especially. A single INVALID is
 * somebody's camera catching a poster; two hundred from one address in a minute
 * is somebody enumerating, and the only way to tell those apart is to have kept
 * both.
 *
 * <p>Runs in its own transaction ({@code REQUIRES_NEW}). The caller's
 * transaction rolls back on any refusal, and without a separate one the audit
 * row would roll back with it — leaving no trace of exactly the attempts most
 * worth tracing. The log has to survive the failure it is describing.
 */
@Service
@RequiredArgsConstructor
public class QrAuditService {

    /** Repeated failures from one address inside this window stop being noise. */
    private static final int FAILURE_BURST_THRESHOLD = 8;
    private static final int FAILURE_WINDOW_MINUTES = 10;

    /** One credential presented from more than this many distinct addresses in
     *  a few minutes. Without a geo-IP database this is the honest version of
     *  "impossible travel": not a claim about geography, but the observation
     *  that one code is being offered from several networks at once — which is
     *  what a shared screenshot looks like from here. */
    private static final int DISTINCT_IP_THRESHOLD = 2;
    private static final int DISTINCT_IP_WINDOW_MINUTES = 5;

    private final QrScanEventRepository scanEventRepository;
    private final UserRepository userRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(QrCredential credential, QrScanOutcome outcome, Long scannerUserId,
                       String clientIp, String userAgent, String detail) {
        String suspicion = assessSuspicion(credential, outcome, clientIp);

        User scanner = scannerUserId == null ? null
                : userRepository.findById(scannerUserId).orElse(null);

        scanEventRepository.save(QrScanEvent.builder()
                .credential(credential)
                .publicId(credential == null ? null : credential.getPublicId())
                .outcome(outcome)
                .scanner(scanner)
                .clientIp(truncate(clientIp, 64))
                .userAgent(truncate(userAgent, 300))
                // Internal only. Never returned to the scanner — see
                // QrScanOutcome on why they are told less than this row knows.
                .detail(truncate(detail, 300))
                .suspicious(suspicion != null)
                .suspicionReason(suspicion)
                .build());
    }

    /**
     * @return why this attempt is worth an admin's attention, or null if it
     *         isn't. Ordered most-specific first so the reason recorded is the
     *         most informative one rather than whichever matched first by luck.
     */
    private String assessSuspicion(QrCredential credential, QrScanOutcome outcome, String clientIp) {
        // Presenting a spent code is the signature of a replayed screenshot. It
        // is also what an honest double-tap looks like, which is why it is
        // flagged for review rather than acted on automatically.
        if (outcome == QrScanOutcome.ALREADY_USED) {
            return "A credential that was already consumed was presented again — possible replay of a copied code.";
        }
        if (outcome == QrScanOutcome.NOT_AUTHORIZED) {
            return "A live credential was presented by someone with no claim on the transaction.";
        }
        if (outcome == QrScanOutcome.RATE_LIMITED) {
            return "Scanning rate limit exceeded.";
        }
        if (credential != null && clientIp != null) {
            long distinct = scanEventRepository.countDistinctIpsForCredential(
                    credential.getId(),
                    LocalDateTime.now().minusMinutes(DISTINCT_IP_WINDOW_MINUTES));
            if (distinct >= DISTINCT_IP_THRESHOLD) {
                return "The same credential was presented from " + distinct
                        + " different networks within " + DISTINCT_IP_WINDOW_MINUTES + " minutes.";
            }
        }
        if (outcome != QrScanOutcome.VALID && clientIp != null) {
            long failures = scanEventRepository.countRecentFailuresFromIp(
                    clientIp, LocalDateTime.now().minusMinutes(FAILURE_WINDOW_MINUTES));
            if (failures >= FAILURE_BURST_THRESHOLD) {
                return failures + " failed verifications from this address in "
                        + FAILURE_WINDOW_MINUTES + " minutes — possible enumeration.";
            }
        }
        return null;
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
