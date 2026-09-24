package com.example.fitlink.qr.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.qr.model.*;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Issues, verifies and consumes QR settlement credentials.
 *
 * <h2>The security model, stated honestly</h2>
 * A QR code that a human can see is a QR code a camera can copy. Nothing here
 * prevents that and nothing claims to. What this class does is make the copy
 * worthless: the image carries an opaque random pointer, and every fact that
 * decides whether it works lives on the server. A photograph is refused because
 * the credential behind it is already spent, or expired a minute ago, or is
 * being presented by somebody with no claim on the transaction.
 *
 * <h2>Order of checks, and why</h2>
 * Rate limit, then signature, then existence, then state, then authorisation.
 * Cheapest and least informative first: an attacker who can get a different
 * error for "no such credential" than for "not yours" has been handed an oracle
 * telling them which guesses were real. Everything that fails, fails the same
 * way to the caller — {@link QrScanOutcome} is what the log gets, not what the
 * scanner is told.
 *
 * <h2>Fail closed</h2>
 * Every path that cannot be sure returns a refusal. Consumption happens in the
 * same transaction as settlement, so if the money cannot move the credential is
 * not spent either; and a lost optimistic-lock race is treated as
 * already-used rather than retried.
 */
@Service
@RequiredArgsConstructor
public class QrCredentialService {

    /**
     * How long one code of a rotating pass — a package's or a membership's —
     * lives.
     *
     * <p>The pass lasts until the package or membership ends; each code drawn
     * for it lasts this long. It is minted on demand in the signed-in app,
     * replaced before it runs out, and every replacement revokes the last, so a
     * screenshot sent anywhere is dead within this many seconds — at once if
     * the device signs out (see {@link QrCredential#getAuthSession}). Thirty by
     * owner decision, 2026-09-12; entry passes used sixty.
     *
     * <p>Sessions and classes do not rotate: their codes live until the session
     * or class ends.
     */
    @Value("${fitlink.qr.ttl-seconds.pass:30}")
    private long passTtlSeconds;

    private final QrCredentialRepository credentialRepository;
    private final QrTokenService tokenService;
    private final TokenCipher tokenCipher;

    // ── issuing ──────────────────────────────────────────────────────────────

    /**
     * A newly minted credential and its raw token, together, exactly once.
     *
     * <p>The token is returned rather than stored anywhere readable, because
     * this is the only moment it exists in the clear. Callers hand it straight
     * to the image renderer and drop it.
     */
    public record Issued(QrCredential credential, String rawToken) {}

    /**
     * A session's code, live until the session ends.
     *
     * <p>Not a fixed window from purchase: the scan happens at the session, which
     * may be days away. It dies the moment the session is over, scanned or not,
     * and a scan spends it ({@link #consume}), so it settles once.
     */
    @Transactional
    public Issued issueForBooking(Booking booking, QrSettlementMode mode) {
        return issue(b -> b.booking(booking).purpose(QrPurpose.SESSION),
                mode, booking.getClient().getUser(), sessionEnd(booking));
    }

    /** A class place's code, live until the class ends — the same rule as a session. */
    @Transactional
    public Issued issueForClass(ClassRegistration registration, QrSettlementMode mode) {
        // Registration rows are reused: cancel and register again and the same
        // row comes back. Its old code is still ACTIVE — it lives until the class
        // ends now — and uq_qr_active_class would refuse the new one.
        credentialRepository.findActiveByClassRegistrationId(registration.getId())
                .ifPresent(previous -> revokeInternal(previous, "Replaced by a new registration"));
        return issue(b -> b.classRegistration(registration).purpose(QrPurpose.CLASS),
                mode, registration.getClient().getUser(), classEnd(registration));
    }

    /**
     * One package visit, drawn on the device that asked.
     *
     * <p>Minted each time the client opens the pass and again before each code
     * runs out — never at purchase. Any live code for the package is revoked
     * first, so one works at a time and it is the one on screen. A scan spends
     * the code, not the package: a session-count package loses one session per
     * scan (QrSettlementService.settlePackage), and the pass lives on until the
     * package ends.
     */
    @Transactional
    public Issued issuePackagePass(ClientPackage clientPackage,
                                   com.example.fitlink.auth.model.AuthSession device) {
        credentialRepository.findActiveByClientPackageId(clientPackage.getId())
                .ifPresent(previous -> revokeReplaced(previous, "Replaced by a newer package pass"));
        QrSettlementMode mode = clientPackage.getPaymentConfirmationStatus()
                == com.example.fitlink.common.model.PaymentConfirmationStatus.PENDING
                ? QrSettlementMode.CONFIRM_CASH : QrSettlementMode.RELEASE_HELD;
        return issue(b -> b.clientPackage(clientPackage).purpose(QrPurpose.PACKAGE).authSession(device),
                mode, clientPackage.getClient().getUser(), LocalDateTime.now().plusSeconds(passTtlSeconds));
    }

    /**
     * A single gym entry.
     *
     * <p>Called every time the client opens their pass, not once when they buy
     * the membership. Any previous live pass is revoked first, so exactly one
     * works at a time and the one that works is the one on screen — which is
     * what turns "a QR you can photograph" into "a QR that was already replaced
     * by the time you sent it to anyone".
     */
    @Transactional
    public Issued issueMembershipEntry(ClientMembership membership,
                                       com.example.fitlink.auth.model.AuthSession device) {
        credentialRepository.findActiveByClientMembershipId(membership.getId())
                .ifPresent(previous -> revokeReplaced(previous, "Replaced by a newer entry pass"));
        // Flushed by the revoke path before the insert, so the partial unique
        // index on (client_membership_id) WHERE status = 'ACTIVE' never sees two.
        QrSettlementMode mode = membership.getPaymentConfirmationStatus()
                == com.example.fitlink.common.model.PaymentConfirmationStatus.PENDING
                ? QrSettlementMode.CONFIRM_CASH : QrSettlementMode.RELEASE_HELD;
        return issue(b -> b.clientMembership(membership).purpose(QrPurpose.MEMBERSHIP).authSession(device),
                mode, membership.getClient().getUser(), LocalDateTime.now().plusSeconds(passTtlSeconds));
    }

    /**
     * Revokes the code a newly drawn pass replaces, answering a lost race as a
     * conflict.
     *
     * <p>Two draws for one pass at once — two tabs on one device, or a screen
     * that asks twice — both find the same live code and both revoke it, and the
     * second revoke loses the optimistic lock. Found in the browser on
     * 2026-09-14, where every second draw answered 500. It is a refusal, not a
     * server fault: the other draw has already put a live code on screen.
     */
    private void revokeReplaced(QrCredential previous, String reason) {
        try {
            revokeInternal(previous, reason);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "A newer code was just drawn for this pass. Refresh and try again.");
        }
    }

    private Issued issue(java.util.function.UnaryOperator<QrCredential.QrCredentialBuilder> shape,
                         QrSettlementMode mode, User subject, LocalDateTime expiresAt) {
        String rawToken = tokenService.mint();
        QrCredential credential = shape.apply(QrCredential.builder())
                .publicId(UUID.randomUUID())
                .tokenHash(tokenService.hash(rawToken))
                // Encrypted, not stored plain: the holder's image has to be
                // redrawable, but a database dump must not be a stack of
                // working credentials. The AES key lives outside the database.
                .tokenEncrypted(tokenCipher.encrypt(rawToken))
                .settlementMode(mode)
                .subject(subject)
                .singleUse(true)
                .expiresAt(expiresAt)
                .status(QrStatus.ACTIVE)
                .build();
        try {
            return new Issued(credentialRepository.saveAndFlush(credential), rawToken);
        } catch (DataIntegrityViolationException e) {
            // The partial unique index caught a second live credential for the
            // same thing. Two devices asking at once; neither should win twice.
            throw new com.example.fitlink.common.exception.ConflictException(
                    "A QR code for this is already active. Refresh and try again.");
        }
    }

    // ── verification ─────────────────────────────────────────────────────────

    /**
     * The result of a verification, before it is narrowed down to what a
     * scanner is allowed to see.
     *
     * @param outcome    the internal truth, for the audit log
     * @param credential the row, when the token resolved to one — null otherwise
     * @param detail     why, for the log only. Never returned over the wire.
     */
    public record Verification(QrScanOutcome outcome, QrCredential credential, String detail) {}

    /**
     * Checks a presented token without consuming it.
     *
     * <p>Read-only and side-effect free on purpose, so the caller can log the
     * attempt and decide separately whether to consume. Splitting it this way is
     * what lets a refusal still be audited: the consuming transaction rolls
     * back, the audit one does not.
     */
    @Transactional(readOnly = true)
    public Verification verify(String token, Long scannerUserId) {
        // Arithmetic before I/O. A fabricated or edited token never reaches the
        // database, which is both a denial-of-service guard and one less timing
        // signal for anyone measuring how long a wrong guess takes.
        if (!tokenService.isAuthentic(token)) {
            return new Verification(QrScanOutcome.INVALID, null, "Signature check failed");
        }

        Optional<QrCredential> found = credentialRepository.findByTokenHash(tokenService.hash(token));
        if (found.isEmpty()) {
            // Well-formed and correctly signed, but hashes to nothing we hold.
            // In practice: a credential that was hard-deleted, or a token from a
            // different environment sharing a key it should not.
            return new Verification(QrScanOutcome.INVALID, null, "No credential for this token hash");
        }
        QrCredential credential = found.get();

        if (credential.getStatus() == QrStatus.REVOKED) {
            return new Verification(QrScanOutcome.REVOKED, credential, "Credential was revoked");
        }
        // A cancelled booking or class place keeps its ACTIVE code — none of the
        // six cancel paths revokes it — and that code now lives until the session
        // would have ended. Refused here, once, for all of them.
        if (subjectCancelled(credential)) {
            boolean noShow = (credential.getBooking() != null
                    && credential.getBooking().getStatus() == com.example.fitlink.booking.model.BookingStatus.NO_SHOW)
                    || (credential.getClassRegistration() != null
                    && credential.getClassRegistration().getStatus()
                            == com.example.fitlink.schedule.model.RegistrationStatus.NO_SHOW);
            return new Verification(QrScanOutcome.REVOKED, credential, noShow
                    ? "The " + credential.getPurpose().name().toLowerCase() + " was marked as a no-show"
                    : "The " + credential.getPurpose().name().toLowerCase() + " was cancelled");
        }
        // A rotating pass works only while the device that drew it is still
        // signed in. A copy forwarded anywhere is refused the moment that
        // session ends, and within thirty seconds regardless.
        if (deviceBindingBroken(credential)) {
            return new Verification(QrScanOutcome.REVOKED, credential,
                    "The device session that showed this pass has ended");
        }
        if (credential.getStatus() == QrStatus.USED) {
            return new Verification(QrScanOutcome.ALREADY_USED, credential, "Already consumed at "
                    + credential.getUsedAt());
        }
        // Checked after used, before authorisation: an expired credential is
        // expired for everyone, and saying so does not tell an attacker whether
        // they would otherwise have been allowed.
        if (credential.isExpired()) {
            return new Verification(QrScanOutcome.EXPIRED, credential, "Expired at "
                    + credential.getExpiresAt());
        }
        // The code is live but what it grants has run out: the package or
        // membership has ended, or a session-count package has nothing left.
        if (subjectSpent(credential)) {
            return new Verification(QrScanOutcome.EXPIRED, credential,
                    "The " + credential.getPurpose().name().toLowerCase() + " has run out");
        }
        if (!isAuthorizedScanner(credential, scannerUserId)) {
            return new Verification(QrScanOutcome.NOT_AUTHORIZED, credential,
                    "Scanner " + scannerUserId + " has no claim on this transaction");
        }
        return new Verification(QrScanOutcome.VALID, credential, null);
    }

    /**
     * Whether this person may consume this credential.
     *
     * <p>Two rules. The scanner must be one of the people the transaction
     * actually concerns — the coach who ran it, or the gym whose room it was.
     * And the scanner must not be the client: a credential the holder can
     * redeem alone is not a confirmation of anything, it is a button that
     * releases money to whoever is holding the phone.
     *
     * <p>{@code scannerUserId} is an authenticated identity: it comes from the
     * session behind the request, not from anything the caller typed. It used to
     * be a claim, and this check used to stop mistakes rather than attackers.
     * With authentication in place it does what it always said it did.
     */
    private boolean isAuthorizedScanner(QrCredential credential, Long scannerUserId) {
        if (scannerUserId == null) return false;
        // The holder can never redeem their own credential.
        if (credential.getSubject() != null
                && scannerUserId.equals(credential.getSubject().getId())) {
            return false;
        }
        if (credential.getAuthorizedScanner() != null) {
            return scannerUserId.equals(credential.getAuthorizedScanner().getId());
        }
        return authorizedScannerIds(credential).contains(scannerUserId);
    }

    /**
     * Whether this code was scanned, through the app, by the booked entity —
     * the coach or gym the booking, class, package or membership is with.
     *
     * <p>USED already implies it: consume() only runs after a successful
     * in-app verify, which checked the scanner. Checked again against the
     * parties as they are now, because this is what lets admin send money, and
     * a scan recorded by somebody who is no longer a party should not.
     */
    public boolean scannedByBookedEntity(QrCredential credential) {
        return credential != null
                && credential.getStatus() == QrStatus.USED
                && credential.getUsedBy() != null
                && isAuthorizedScanner(credential, credential.getUsedBy().getId());
    }

    /** Everyone with a legitimate claim on this transaction. Derived at verify
     *  time rather than frozen at issue time, so a gym reassigning a coach does
     *  not strand a credential nobody can scan. */
    private Set<Long> authorizedScannerIds(QrCredential credential) {
        Set<Long> allowed = new HashSet<>();
        switch (credential.getPurpose()) {
            case SESSION -> {
                Booking b = credential.getBooking();
                addCoachAndGym(allowed, b.getCoach());
            }
            case PACKAGE -> addCoachAndGym(allowed, credential.getClientPackage().getCoach());
            case CLASS -> {
                var schedule = credential.getClassRegistration().getClassSchedule();
                if (schedule.getGym() != null && schedule.getGym().getManager() != null) {
                    allowed.add(schedule.getGym().getManager().getId());
                }
                if (schedule.getCoachProfile() != null) {
                    allowed.add(schedule.getCoachProfile().getUser().getId());
                }
            }
            case MEMBERSHIP -> {
                var gym = credential.getClientMembership().getGym();
                if (gym != null && gym.getManager() != null) allowed.add(gym.getManager().getId());
            }
        }
        return allowed;
    }

    private void addCoachAndGym(Set<Long> allowed, CoachProfile coach) {
        if (coach == null) return;
        if (coach.getUser() != null) allowed.add(coach.getUser().getId());
        // A gym settles for the coaches affiliated to it — the same rule the
        // cash desk already follows, because that is where the client is.
        if (coach.getAffiliatedGym() != null && coach.getAffiliatedGym().getManager() != null) {
            allowed.add(coach.getAffiliatedGym().getManager().getId());
        }
    }

    /**
     * Marks a credential spent.
     *
     * <p>Runs in the caller's transaction, next to the settlement, so the two
     * commit or roll back together. {@code saveAndFlush} forces the version
     * check now rather than at commit, which is what turns two simultaneous
     * scans of one photographed code into one success and one refusal instead
     * of two payouts.
     *
     * @return false when another scan won the race — the caller should report
     *         it as already-used, which is exactly what it is.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean consume(QrCredential credential, User scanner) {
        try {
            credential.setStatus(QrStatus.USED);
            credential.setUsedAt(LocalDateTime.now());
            credential.setUsedBy(scanner);
            credential.setUseCount(credential.getUseCount() + 1);
            credentialRepository.saveAndFlush(credential);
            return true;
        } catch (ObjectOptimisticLockingFailureException e) {
            return false;
        }
    }

    // ── administration ───────────────────────────────────────────────────────

    @Transactional
    public QrCredential revoke(UUID publicId, String reason) {
        QrCredential credential = credentialRepository.findByPublicId(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("No QR credential " + publicId));
        revokeInternal(credential, reason);
        return credential;
    }

    private void revokeInternal(QrCredential credential, String reason) {
        if (credential.getStatus() != QrStatus.ACTIVE) return;
        credential.setStatus(QrStatus.REVOKED);
        credential.setRevokedAt(LocalDateTime.now());
        credential.setRevokedReason(reason);
        // Flushed so the partial unique index frees up before a replacement is
        // inserted in the same transaction.
        credentialRepository.saveAndFlush(credential);
    }

    /**
     * Replaces a credential with a fresh one, keeping the link between them.
     *
     * <p>Revoke-then-issue rather than edit-in-place: the old token stays in the
     * table as REVOKED, so a copy of it that turns up later is refused and
     * recorded rather than simply not found. A regenerated credential that
     * erased its predecessor would erase the evidence with it.
     */
    @Transactional
    public Issued regenerate(UUID publicId) {
        QrCredential previous = credentialRepository.findByPublicId(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("No QR credential " + publicId));
        // A rotating pass belongs to the device that draws it. One regenerated
        // here would be bound to no session and refused at every scan.
        if (rotatesOnDevice(previous)) {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "Package and membership passes are drawn in the client's own app — there is nothing to regenerate.");
        }
        boolean settlesOnce = previous.getPurpose() == QrPurpose.SESSION
                || previous.getPurpose() == QrPurpose.CLASS;
        // A session or class is confirmed once. Regenerating a spent code used to
        // mint a fresh ACTIVE one for the same booking — revokeInternal skips
        // anything not ACTIVE — and that second code scanned, settled and paid
        // points again.
        if (settlesOnce && previous.getStatus() == QrStatus.USED) {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "This code has already been scanned. A session or class is confirmed once.");
        }
        LocalDateTime expiresAt = expiryFor(previous);
        if (settlesOnce && !expiresAt.isAfter(LocalDateTime.now())) {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "This " + previous.getPurpose().name().toLowerCase() + " has already ended.");
        }
        revokeInternal(previous, "Regenerated");

        String rawToken = tokenService.mint();
        QrCredential replacement = QrCredential.builder()
                .publicId(UUID.randomUUID())
                .tokenHash(tokenService.hash(rawToken))
                .tokenEncrypted(tokenCipher.encrypt(rawToken))
                .purpose(previous.getPurpose())
                .settlementMode(previous.getSettlementMode())
                .booking(previous.getBooking())
                .classRegistration(previous.getClassRegistration())
                .clientPackage(previous.getClientPackage())
                .clientMembership(previous.getClientMembership())
                .subject(previous.getSubject())
                .authorizedScanner(previous.getAuthorizedScanner())
                .singleUse(previous.getSingleUse())
                .expiresAt(expiresAt)
                .status(QrStatus.ACTIVE)
                .rotatedFrom(previous)
                .build();
        return new Issued(credentialRepository.saveAndFlush(replacement), rawToken);
    }

    /**
     * Moves a session's code to the booking's new end time.
     *
     * <p>Approving a reschedule is the only thing that moves a booked session —
     * a booked slot cannot be retimed and a class's times cannot be edited — so
     * this is the one place expiry has to follow. It also revives a code that
     * lapsed under the old fifteen-minute rule, which is right: the session it
     * settles is still ahead.
     */
    @Transactional
    public void followReschedule(Booking booking) {
        credentialRepository.findActiveByBookingId(booking.getId()).ifPresent(credential -> {
            credential.setExpiresAt(sessionEnd(booking));
            credentialRepository.save(credential);
        });
    }

    /**
     * Deletes codes dead for longer than {@code retentionDays}. What counts as
     * dead, and what is kept regardless, is {@link QrCredentialSweeper}'s
     * javadoc.
     *
     * @return how many rows were removed
     */
    @Transactional
    public int purgeDead(int retentionDays) {
        return credentialRepository.deleteDeadBefore(
                LocalDateTime.now().minusDays(retentionDays));
    }

    /** When a code for this purpose should stop working, were it issued now. */
    private LocalDateTime expiryFor(QrCredential credential) {
        return switch (credential.getPurpose()) {
            case SESSION    -> sessionEnd(credential.getBooking());
            case CLASS      -> classEnd(credential.getClassRegistration());
            case PACKAGE, MEMBERSHIP -> LocalDateTime.now().plusSeconds(passTtlSeconds);
        };
    }

    private static LocalDateTime sessionEnd(Booking booking) {
        return booking.getScheduledEnd();
    }

    private static LocalDateTime classEnd(ClassRegistration registration) {
        var schedule = registration.getClassSchedule();
        return schedule.getClassDate().atTime(schedule.getEndTime());
    }

    /**
     * Whether the booking or class place this code settles has been cancelled —
     * or, for a session, marked a no-show, which is just as final: neither may
     * become ATTENDED by a scan (BookingLifecycleStatus). Reads lazy
     * associations, so call it inside a transaction.
     */
    public static boolean subjectCancelled(QrCredential credential) {
        return switch (credential.getPurpose()) {
            case SESSION -> credential.getBooking() != null
                    && (credential.getBooking().getStatus()
                            == com.example.fitlink.booking.model.BookingStatus.CANCELLED
                        || credential.getBooking().getStatus()
                            == com.example.fitlink.booking.model.BookingStatus.NO_SHOW);
            case CLASS -> credential.getClassRegistration() != null
                    && (credential.getClassRegistration().getStatus()
                            == com.example.fitlink.schedule.model.RegistrationStatus.CANCELLED
                        || credential.getClassRegistration().getStatus()
                            == com.example.fitlink.schedule.model.RegistrationStatus.NO_SHOW);
            case PACKAGE, MEMBERSHIP -> false;
        };
    }

    /** Package and membership passes rotate on the device that shows them. */
    public static boolean rotatesOnDevice(QrCredential credential) {
        return credential.getPurpose() == QrPurpose.PACKAGE
                || credential.getPurpose() == QrPurpose.MEMBERSHIP;
    }

    /**
     * Whether a rotating pass has lost the device session that drew it. No
     * session at all counts as lost: the column is set null when the sweeper
     * deletes a dead session, and "unbound" must never read as "fine".
     * Reads a lazy association, so call it inside a transaction.
     */
    public static boolean deviceBindingBroken(QrCredential credential) {
        if (!rotatesOnDevice(credential)) return false;
        var device = credential.getAuthSession();
        return device == null || !device.isLive();
    }

    /**
     * Whether the package or membership behind a live pass has run out — ended,
     * or a session-count package with no sessions left. Sessions reserved by
     * upcoming bookings are checked where a session is actually taken
     * (ClientPackageService.requireScannable); this is the cheap check.
     */
    public static boolean subjectSpent(QrCredential credential) {
        LocalDateTime now = LocalDateTime.now();
        return switch (credential.getPurpose()) {
            case PACKAGE -> {
                ClientPackage pkg = credential.getClientPackage();
                yield pkg != null
                        && ((pkg.getExpiresAt() != null && !pkg.getExpiresAt().isAfter(now))
                            || (pkg.getSessionsRemaining() != null && pkg.getSessionsRemaining() <= 0));
            }
            case MEMBERSHIP -> {
                ClientMembership membership = credential.getClientMembership();
                yield membership != null && !membership.getExpiresAt().isAfter(now);
            }
            case SESSION, CLASS -> false;
        };
    }

    /** The raw token for a credential, decrypted for rendering only. Never
     *  returned by an endpoint — the image renderer is its only caller. */
    public String rawTokenFor(QrCredential credential) {
        return tokenCipher.decrypt(credential.getTokenEncrypted());
    }
}
