package com.example.fitlink.it;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrPurpose;
import com.example.fitlink.qr.model.QrScanEvent;
import com.example.fitlink.qr.model.QrScanOutcome;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.repository.QrScanEventRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrCredentialSweeper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * `qr_credentials` stops growing forever, without deleting anything that is
 * still read or still pointed at.
 *
 * <h2>Why it matters now</h2>
 * Package and membership passes rotate every thirty seconds while My passes is
 * open, each refresh revoking the last, and nothing ever deleted a row.
 * {@code QrCredentialSweeper} is what was missing.
 *
 * <h2>Why most of these tests are about what is NOT deleted</h2>
 * Deleting every old row would be the obvious implementation and wrong three
 * ways. A USED code is how the reservation count and the missing-plan refund
 * know a package session was taken. A code a scan event points at is behind a
 * foreign key with no cascade — the purge would fail outright — and is the
 * audit trail. A code a regenerated one was rotated from is behind the other
 * foreign key. Each of those has a test here, and each is the one a future
 * "simplification" of the delete would break.
 *
 * <p><b>Verified able to fail</b>, each once, 2026-09-14. Dropping the
 * scan-event exclusion fails {@code scannedDeadCodeIsKept}, and dropping the
 * rotation exclusion fails {@code rotatedFromIsKeptUntilItsReplacementGoes} —
 * both with the foreign-key violation, which in production would fail the
 * whole daily purge as soon as one dead code had ever been scanned. A cutoff of
 * {@code now()} fails {@code recentlyRevokedSurvives}; letting USED rows match
 * fails {@code usedIsKept}.
 */
class QrCredentialPurgeIT extends IntegrationTestBase {

    /** The sweeper's own number, so a test below fails if it drifts from the owner's seven days. */
    private static final int RETENTION_DAYS = QrCredentialSweeper.RETENTION_DAYS;

    @Autowired private QrCredentialService credentialService;
    @Autowired private QrCredentialRepository credentialRepository;
    @Autowired private QrScanEventRepository scanEventRepository;
    @Autowired private BookingRepository bookingRepository;

    private Long bookingId;

    @BeforeEach
    void aBooking() {
        bookingId = fixtures.paidSession(new BigDecimal("200.00"), SettlementStatus.RELEASED).bookingId();
    }

    private static LocalDateTime daysAgo(int days) {
        return LocalDateTime.now().minusDays(days);
    }

    // ── what goes ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("a code revoked long ago is deleted")
    void longRevokedIsPurged() {
        Long id = credential(QrStatus.REVOKED, daysAgo(45), daysAgo(45), null);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isEqualTo(1);
        assertThat(credentialRepository.findById(id)).isEmpty();
    }

    @Test
    @DisplayName("retention is seven days (owner decision 2026-09-14): a code revoked ten days ago is deleted")
    void tenDaysRevokedIsPurged() {
        assertThat(RETENTION_DAYS).isEqualTo(7);
        Long id = credential(QrStatus.REVOKED, daysAgo(10), daysAgo(10), null);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isEqualTo(1);
        assertThat(credentialRepository.findById(id)).isEmpty();
    }

    @Test
    @DisplayName("an ACTIVE code long past expiry — a pass whose app closed — is deleted")
    void longExpiredActiveIsPurged() {
        Long id = credential(QrStatus.ACTIVE, daysAgo(45), null, null);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isEqualTo(1);
        assertThat(credentialRepository.findById(id)).isEmpty();
    }

    @Test
    @DisplayName("a revoked row with no revoked_at falls back to its expiry")
    void revokedWithoutTimestampUsesExpiry() {
        Long id = credential(QrStatus.REVOKED, daysAgo(45), null, null);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isEqualTo(1);
        assertThat(credentialRepository.findById(id)).isEmpty();
    }

    // ── what stays ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("a code revoked days ago survives, so it can still be explained")
    void recentlyRevokedSurvives() {
        Long id = credential(QrStatus.REVOKED, daysAgo(2), daysAgo(2), null);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isZero();
        assertThat(credentialRepository.findById(id)).isPresent();
    }

    @Test
    @DisplayName("a live code is never touched")
    void liveSurvives() {
        Long id = credential(QrStatus.ACTIVE, LocalDateTime.now().plusDays(3), null, null);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isZero();
        assertThat(credentialRepository.findById(id)).isPresent();
    }

    @Test
    @DisplayName("a USED code is kept at any age — it records that a package session was taken")
    void usedIsKept() {
        Long id = credential(QrStatus.USED, daysAgo(400), null, null);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isZero();
        assertThat(credentialRepository.existsUsedByBookingId(bookingId)).isTrue();
        assertThat(credentialRepository.findById(id)).isPresent();
    }

    @Test
    @DisplayName("a dead code a scan event points at is kept, and so is the event")
    void scannedDeadCodeIsKept() {
        Long id = credential(QrStatus.REVOKED, daysAgo(45), daysAgo(45), null);
        Long eventId = scanEvent(id);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isZero();
        assertThat(credentialRepository.findById(id)).isPresent();
        assertThat(scanEventRepository.findById(eventId)).isPresent();
    }

    @Test
    @DisplayName("a dead code a surviving one was regenerated from is kept, and goes once its replacement does")
    void rotatedFromIsKeptUntilItsReplacementGoes() {
        Long original = credential(QrStatus.REVOKED, daysAgo(60), daysAgo(60), null);
        Long replacement = credential(QrStatus.USED, daysAgo(50), null, original);

        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isZero();
        assertThat(credentialRepository.findById(original)).isPresent();

        // The replacement leaves by some other road; the original is now free.
        credentialRepository.deleteById(replacement);
        assertThat(credentialService.purgeDead(RETENTION_DAYS)).isEqualTo(1);
        assertThat(credentialRepository.findById(original)).isEmpty();
    }

    // ── the world ────────────────────────────────────────────────────────────

    private Long credential(QrStatus status, LocalDateTime expiresAt, LocalDateTime revokedAt,
                            Long rotatedFromId) {
        return inTransaction(() -> {
            Booking booking = bookingRepository.findById(bookingId).orElseThrow();
            return credentialRepository.save(QrCredential.builder()
                    .publicId(UUID.randomUUID())
                    .tokenHash(UUID.randomUUID().toString().replace("-", ""))
                    .tokenEncrypted("not-a-real-token")
                    .purpose(QrPurpose.SESSION)
                    .settlementMode(QrSettlementMode.RELEASE_HELD)
                    .booking(booking)
                    .subject(booking.getClient().getUser())
                    .expiresAt(expiresAt)
                    .status(status)
                    .revokedAt(revokedAt)
                    .usedAt(status == QrStatus.USED ? expiresAt.minusHours(1) : null)
                    .useCount(status == QrStatus.USED ? 1 : 0)
                    .rotatedFrom(rotatedFromId == null ? null
                            : credentialRepository.getReferenceById(rotatedFromId))
                    .build()).getId();
        });
    }

    private Long scanEvent(Long credentialId) {
        return inTransaction(() -> scanEventRepository.save(QrScanEvent.builder()
                .credential(credentialRepository.getReferenceById(credentialId))
                .outcome(QrScanOutcome.REVOKED)
                .clientIp("127.0.0.1")
                .build()).getId());
    }
}
