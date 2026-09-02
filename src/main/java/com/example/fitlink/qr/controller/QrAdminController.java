package com.example.fitlink.qr.controller;

import jakarta.validation.Valid;
import com.example.fitlink.platform.repository.PlatformAccountRepository;
import com.example.fitlink.qr.dto.QrDtos.*;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrScanEvent;
import com.example.fitlink.qr.model.QrScanOutcome;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.repository.QrScanEventRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The administrative side, kept on its own {@code /api/admin/qr} prefix and
 * deliberately not reachable from the verification path.
 *
 * <p>The separation is the point. Verification is a public endpoint that any
 * phone can reach and therefore tells the caller almost nothing; everything that
 * *is* informative — listing credentials, reading scan history, seeing why a
 * refusal happened — lives here instead. One endpoint per audience, with the
 * loud one behind whatever access control the application eventually grows.
 *
 * <p><b>Unenforced today.</b> There is no authentication in this application, so
 * "admin" is a routing convention rather than a guarantee. The split still
 * matters: it means adding real authorisation later is a filter on one prefix,
 * not an audit of every handler.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/qr")
public class QrAdminController {

    private static final int DEFAULT_LIMIT = 100;

    private final QrCredentialRepository credentialRepository;
    private final QrScanEventRepository scanEventRepository;
    private final QrCredentialService credentialService;
    private final PlatformAccountRepository platformAccountRepository;

    /** Header counters, including how much money is currently sitting in escrow
     *  waiting on scans that have not happened. */
    @GetMapping("/stats")
    @Transactional(readOnly = true)
    public ResponseEntity<QrStatsResponse> stats() {
        LocalDateTime dayAgo = LocalDateTime.now().minusHours(24);
        BigDecimal held = platformAccountRepository.findSingleton()
                .map(a -> a.getCreditBalance()).orElse(BigDecimal.ZERO);
        return ResponseEntity.ok(new QrStatsResponse(
                credentialRepository.countLive(LocalDateTime.now()),
                credentialRepository.countByStatus(QrStatus.USED),
                credentialRepository.countByStatus(QrStatus.REVOKED),
                scanEventRepository.countSince(dayAgo),
                scanEventRepository.countSuspiciousSince(dayAgo),
                held));
    }

    /** @param status ACTIVE / USED / REVOKED, or omitted for all
     *  @param liveOnly true to exclude anything already expired by the clock */
    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<List<AdminQrResponse>> list(
            @RequestParam(required = false) QrStatus status,
            @RequestParam(defaultValue = "false") boolean liveOnly,
            @RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit) {
        return ResponseEntity.ok(credentialRepository
                .search(status, liveOnly, LocalDateTime.now(),
                        PageRequest.of(0, Math.clamp(limit, 1, 500)))
                .stream().map(this::toAdminResponse).toList());
    }

    /** One credential and every attempt ever made against it. */
    @GetMapping("/{publicId}")
    @Transactional(readOnly = true)
    public ResponseEntity<QrDetailResponse> detail(@PathVariable UUID publicId) {
        QrCredential credential = credentialRepository.findByPublicId(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("No QR credential " + publicId));
        List<ScanEventResponse> scans = scanEventRepository.findByCredentialId(credential.getId())
                .stream().map(QrAdminController::toScanResponse).toList();
        return ResponseEntity.ok(new QrDetailResponse(toAdminResponse(credential), scans));
    }

    /** The security-alerts feed: every attempt the fraud checks flagged, newest
     *  first. Replays, credentials offered from several networks at once, and
     *  bursts of failures from one address all land here. */
    @GetMapping("/alerts")
    @Transactional(readOnly = true)
    public ResponseEntity<List<ScanEventResponse>> alerts(
            @RequestParam(defaultValue = "50") int limit) {
        return ResponseEntity.ok(scanEventRepository
                .findSuspicious(PageRequest.of(0, Math.clamp(limit, 1, 200)))
                .stream().map(QrAdminController::toScanResponse).toList());
    }

    /** Kills a credential immediately. The row stays, so a copy presented later
     *  is refused *and recorded* rather than merely not found. */
    @PostMapping("/{publicId}/revoke")
    public ResponseEntity<AdminQrResponse> revoke(@PathVariable UUID publicId,
                                                  @Valid @RequestBody(required = false) RevokeRequest request) {
        String reason = request == null || request.reason() == null || request.reason().isBlank()
                ? "Revoked by an administrator" : request.reason();
        return ResponseEntity.ok(toAdminResponse(credentialService.revoke(publicId, reason)));
    }

    /** Replaces a credential with a fresh one, revoking the old. Returns the new
     *  row — never the new token, which only the holder's image endpoint renders. */
    @PostMapping("/{publicId}/regenerate")
    public ResponseEntity<AdminQrResponse> regenerate(@PathVariable UUID publicId) {
        return ResponseEntity.ok(toAdminResponse(credentialService.regenerate(publicId).credential()));
    }

    // ── mapping ──────────────────────────────────────────────────────────────

    private AdminQrResponse toAdminResponse(QrCredential c) {
        List<QrScanEvent> scans = scanEventRepository.findByCredentialId(c.getId());
        return new AdminQrResponse(
                c.getPublicId().toString(),
                c.getPurpose().name(),
                c.getSettlementMode().name(),
                // EXPIRED is derived, not stored — a credential past its expiry
                // is expired whether or not a sweeper has noticed.
                c.getStatus() == QrStatus.ACTIVE && c.isExpired() ? "EXPIRED" : c.getStatus().name(),
                c.getSubject().getFullName(),
                QrHolderController.subjectLabel(c),
                c.getAuthorizedScanner() == null ? null : c.getAuthorizedScanner().getFullName(),
                Boolean.TRUE.equals(c.getSingleUse()),
                c.getCreatedAt() == null ? null : c.getCreatedAt().toString(),
                c.getExpiresAt().toString(),
                c.getUsedAt() == null ? null : c.getUsedAt().toString(),
                c.getUsedBy() == null ? null : c.getUsedBy().getFullName(),
                c.getRevokedReason(),
                scans.size(),
                (int) scans.stream().filter(e -> e.getOutcome() != QrScanOutcome.VALID).count());
    }

    private static ScanEventResponse toScanResponse(QrScanEvent e) {
        return new ScanEventResponse(
                e.getId(),
                e.getOutcome().name(),
                e.getScanner() == null ? null : e.getScanner().getFullName(),
                e.getClientIp(),
                e.getScannedAt() == null ? null : e.getScannedAt().toString(),
                Boolean.TRUE.equals(e.getSuspicious()),
                e.getSuspicionReason());
        // `detail` is deliberately not mapped: it is the internal reason a
        // refusal happened and stays server-side even from an admin screen,
        // because that screen is one XSS away from being an attacker's.
    }
}
