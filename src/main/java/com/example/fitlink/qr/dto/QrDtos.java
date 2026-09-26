package com.example.fitlink.qr.dto;

import java.math.BigDecimal;
import java.util.List;

public final class QrDtos {
    private QrDtos() {}

    /**
     * What a scanner sends: the token, and nothing else that matters.
     *
     * <p>{@code token} carries exactly what the in-app camera read — the whole
     * {@code FITLINK:REDEEM:v1:<token>} payload (see QrPayload), unparsed. The
     * server takes the envelope off, so the format lives in one place. There is
     * no gym id, coach id or role here, and there never will be: which gym or
     * coach is scanning is whoever the session says it is.
     *
     * <p>The token comes in the body, never the query string — query strings end
     * up in access logs, browser history and Referer headers, and a credential
     * in any of those is a credential leaked.
     *
     * <p>{@code scannerUserId} is <b>ignored</b>. It is kept only so older
     * clients still parse, and reading it would reintroduce exactly the flaw
     * authentication was added to close: the scanner's identity now comes from
     * their session, not from a number they chose. Delete it once no deployed
     * client sends it.
     */
    public record VerifyRequest(String token, Long scannerUserId) {}

    /**
     * What a scanner is told.
     *
     * <p>Deliberately coarser than what the server knows. "This token never
     * existed", "it was revoked" and "it is signed but unknown here" all come
     * back as INVALID, because an attacker who can tell those apart has been
     * given a way to test guesses. The reason lives in the audit log instead.
     *
     * <p>{@code status} is one of VALID, EXPIRED, ALREADY_USED, INVALID,
     * NOT_AUTHORIZED, TOO_MANY_ATTEMPTS.
     */
    public record VerifyResponse(
            String status,
            /** Headline for the result screen. */
            String message,
            /** Only populated on VALID, and only with what the person holding
             *  the scanner needs in order to act: who is in front of them and
             *  what they are being let in for. */
            String subjectName,
            String purpose,
            BigDecimal amountSettled,
            String pointsAwarded,
            /** Server clock, VALID only — the time shown on the success screen,
             *  so a desk tablet with a wrong clock cannot misreport it. */
            String redeemedAt
    ) {
        public static VerifyResponse refused(String status, String message) {
            return new VerifyResponse(status, message, null, null, null, null, null);
        }
    }

    /** The holder's view of their own credential. Carries no token — the image
     *  endpoint is the only thing that ever renders one. */
    public record MyQrResponse(
            String publicId,
            String purpose,
            String settlementMode,
            String status,
            String expiresAt,
            long secondsRemaining,
            String imageUrl,
            String subjectLabel
    ) {}

    /** The admin dashboard's row. */
    public record AdminQrResponse(
            String publicId,
            String purpose,
            String settlementMode,
            /** ACTIVE / EXPIRED / USED / REVOKED — expired is derived from the
             *  clock, not stored, so it can appear here without appearing in
             *  the status column. */
            String status,
            String subjectName,
            String subjectLabel,
            String authorizedScannerName,
            boolean singleUse,
            String createdAt,
            String expiresAt,
            String usedAt,
            String usedByName,
            String revokedReason,
            int scanCount,
            int failedScanCount
    ) {}

    public record ScanEventResponse(
            Long id,
            String outcome,
            String scannerName,
            String clientIp,
            String scannedAt,
            boolean suspicious,
            String suspicionReason
    ) {}

    public record QrDetailResponse(AdminQrResponse credential, List<ScanEventResponse> scans) {}

    /** The dashboard header. */
    public record QrStatsResponse(
            long live,
            long used,
            long revoked,
            long scansLast24h,
            long suspiciousLast24h,
            BigDecimal platformHeldBalance
    ) {}

    public record RevokeRequest(String reason) {}

    /**
     * One row of admin's Send money queue: card or credit money held in admin
     * credit for a coach and/or gym.
     *
     * @param source       PAYMENT (session, class, package) or MEMBERSHIP — says
     *                     which send endpoint {@code id} belongs to
     * @param status       READY, LATE_CANCELLATION, PAYEE_SUSPENDED, or SENT
     *                     on the reply to a send
     * @param readyToSend  status == READY; the server re-checks on send anyway
     * @param scannedByName who scanned the code — the booked coach or gym when
     *                     READY, the stray scanner otherwise
     * @param total        what is still held — both shares, or the one left
     *                     after the other was sent; on a send's reply, what
     *                     that send paid
     * @param coachStatus  the coach's share on its own (owner decision
     *                     2026-09-19): SENT, PAYEE_SUSPENDED, or the row's
     *                     scan status; null when the coach is owed nothing
     * @param gymStatus    the same for the gym's share
     */
    public record PayoutResponse(
            String source,
            Long id,
            String purpose,
            String clientName,
            String itemLabel,
            String coachName,
            BigDecimal coachAmount,
            String gymName,
            BigDecimal gymAmount,
            BigDecimal total,
            String status,
            boolean readyToSend,
            boolean sent,
            String scannedAt,
            String scannedByName,
            String paidAt,
            String coachStatus,
            String gymStatus,
            /** The booking's / class place's lifecycle, or the package's /
             *  membership's ACTIVE / EXPIRED — for admin to follow. */
            String sourceStatus,
            /** ADMIN_DECIDES (booking, class) or ON_PAYMENT (package,
             *  membership: payable as soon as the payment is received). */
            String payoutModel,
            // ── phase_bt: hold / override / send to client ──
            /** BOOKING, CLASS, PACKAGE or MEMBERSHIP. */
            String sourceType,
            /** The booking, class registration, client package or membership. */
            Long sourceId,
            /** What the client paid — the money FitLink received. */
            BigDecimal amountPaid,
            /** The payment provider's reference, when there is one. */
            String paymentReference,
            /** Set while admin holds that share (it is not sent until released). */
            String coachHeldAt,
            String coachHoldReason,
            String gymHeldAt,
            String gymHoldReason,
            /** When a share already went on its own. */
            String coachSentAt,
            String gymSentAt,
            /** Sending now is before the normal lifecycle stage (a booking or
             *  class place not yet COMPLETED): allowed, logged as an override. */
            boolean overrideNeeded,
            /** The most "Send to client" can return: what FitLink still holds. */
            BigDecimal clientRefundable,
            /** Why the share's last send FAILED (nothing moved), while it is FAILED. */
            String coachPayoutError,
            String gymPayoutError,
            // ── Token-paid purchases (2026-09-26) ──
            /** Who each share is owed to, so admin can total pending money per
             *  coach and per gym (names are not unique). Null with no share. */
            Long coachProfileId,
            Long gymId,
            /** Tokens the client paid with; null when paid by card. The shares
             *  above are EGP either way — providers are paid in money. */
            Integer tokensPaid,
            /** Tokens given back to the client since (a cancellation or refund). */
            Integer tokensRefunded
    ) {}

    /**
     * One held payment as the coach or gym it is owed to sees it: their own
     * share, and whether the scan has happened. {@code status} is one of
     * QrPayoutService's queue statuses — READY means scanned and waiting for
     * admin to send. The other party's share and the scanner's name are left
     * out; neither is this party's business.
     */
    public record WaitingPayoutResponse(
            String source,
            Long id,
            String purpose,
            String clientName,
            String itemLabel,
            BigDecimal amount,
            String status,
            String scannedAt,
            String paidAt
    ) {}

    /** Optional reason for a send, a hold or a release (phase_bt). */
    public record PayoutActionRequest(
            @jakarta.validation.constraints.Size(max = 500, message = "The reason is too long (500 characters at most).")
            String reason) {}

    /** Admin's "Send to client": an amount up to what FitLink still holds, and why. */
    public record ClientPayoutRequest(
            @jakarta.validation.constraints.NotNull(message = "Enter an amount to send to the client.")
            @jakarta.validation.constraints.DecimalMin(value = "0.01", message = "The amount must be at least EGP 0.01.")
            @jakarta.validation.constraints.Digits(integer = 8, fraction = 2,
                    message = "Enter the amount in pounds and piastres, e.g. 150.50.")
            BigDecimal amount,
            @jakarta.validation.constraints.NotBlank(message = "Say why the client is being sent this money.")
            @jakarta.validation.constraints.Size(max = 500, message = "The reason is too long (500 characters at most).")
            String reason
    ) {}
}
