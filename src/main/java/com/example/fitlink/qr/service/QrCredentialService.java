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
     * How long a settlement credential lives.
     *
     * <p>Long enough to walk from the door to the desk, short enough that a
     * screenshot forwarded to a friend has gone stale before they arrive.
     * Configurable because the right answer differs by venue, not because any
     * value here is arbitrary.
     */
    @Value("${fitlink.qr.ttl-seconds.settlement:900}")
    private long settlementTtlSeconds;

    /**
     * How long a gym-entry pass lives.
     *
     * <p>Much shorter, because it is minted on demand and replaced immediately:
     * the client's app always shows a fresh one, so there is no reason for an
     * old one to keep working. This is the number that makes a shared
     * screenshot useless.
     */
    @Value("${fitlink.qr.ttl-seconds.entry:60}")
    private long entryTtlSeconds;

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

    @Transactional
    public Issued issueForBooking(Booking booking, QrSettlementMode mode) {
        return issue(b -> b.booking(booking).purpose(QrPurpose.SESSION),
                mode, booking.getClient().getUser(), settlementTtlSeconds);
    }

    @Transactional
    public Issued issueForClass(ClassRegistration registration, QrSettlementMode mode) {
        return issue(b -> b.classRegistration(registration).purpose(QrPurpose.CLASS),
                mode, registration.getClient().getUser(), settlementTtlSeconds);
    }

    @Transactional
    public Issued issueForPackage(ClientPackage clientPackage, QrSettlementMode mode) {
        return issue(b -> b.clientPackage(clientPackage).purpose(QrPurpose.PACKAGE),
                mode, clientPackage.getClient().getUser(), settlementTtlSeconds);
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
    public Issued issueMembershipEntry(ClientMembership membership) {
        credentialRepository.findActiveByClientMembershipId(membership.getId())
                .ifPresent(previous -> revokeInternal(previous, "Replaced by a newer entry pass"));
        // Flushed by the revoke path before the insert, so the partial unique
        // index on (client_membership_id) WHERE status = 'ACTIVE' never sees two.
        QrSettlementMode mode = membership.getPaymentConfirmationStatus()
                == com.example.fitlink.common.model.PaymentConfirmationStatus.PENDING
                ? QrSettlementMode.CONFIRM_CASH : QrSettlementMode.RELEASE_HELD;
        return issue(b -> b.clientMembership(membership).purpose(QrPurpose.MEMBERSHIP),
                mode, membership.getClient().getUser(), entryTtlSeconds);
    }

    private Issued issue(java.util.function.UnaryOperator<QrCredential.QrCredentialBuilder> shape,
                         QrSettlementMode mode, User subject, long ttlSeconds) {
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
                .expiresAt(LocalDateTime.now().plusSeconds(ttlSeconds))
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
                .expiresAt(LocalDateTime.now().plusSeconds(
                        previous.getPurpose() == QrPurpose.MEMBERSHIP
                                ? entryTtlSeconds : settlementTtlSeconds))
                .status(QrStatus.ACTIVE)
                .rotatedFrom(previous)
                .build();
        return new Issued(credentialRepository.saveAndFlush(replacement), rawToken);
    }

    /** The raw token for a credential, decrypted for rendering only. Never
     *  returned by an endpoint — the image renderer is its only caller. */
    public String rawTokenFor(QrCredential credential) {
        return tokenCipher.decrypt(credential.getTokenEncrypted());
    }
}
