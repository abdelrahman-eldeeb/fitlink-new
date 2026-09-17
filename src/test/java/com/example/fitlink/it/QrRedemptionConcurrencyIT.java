package com.example.fitlink.it;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.it.support.Fixtures;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrSettlementService;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test 3 — the same photographed QR code scanned twice at once.
 *
 * <p>The guard is {@code QrCredential.@Version}. Both scans read status=ACTIVE
 * and both decide to consume; the loser's UPDATE matches no row, Hibernate
 * throws, and {@code QrCredentialService.consume} turns that into a refusal.
 * Because {@code consumeAndSettle} runs the spend and the settlement in one
 * transaction, the loser's settlement rolls back with it — which is the whole
 * point: a credential is not spent unless the money moved, and the money does
 * not move twice.
 *
 * <p>{@code use_count} is asserted directly. The column exists because a value
 * above 1 would be evidence the atomic guard failed, and this is the test that
 * is entitled to say so.
 *
 * <p><b>Verified able to fail.</b> Remove {@code @Version} from
 * {@code QrCredential.version} (leaving the column, which is NOT NULL with a
 * default) and both scans win: two settlements, {@code use_count} of 2.
 */
class QrRedemptionConcurrencyIT extends IntegrationTestBase {

    private static final int THREADS = 8;
    private static final BigDecimal PRICE = new BigDecimal("200.00");

    @Autowired private QrCredentialService credentialService;
    @Autowired private QrSettlementService settlementService;
    @Autowired private QrCredentialRepository credentialRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private UserRepository userRepository;

    @Test
    @DisplayName("eight simultaneous scans of one credential settle it exactly once")
    void consumesOnce() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);

        Long credentialId = inTransaction(() -> {
            Booking booking = bookingRepository.findById(session.bookingId()).orElseThrow();
            return credentialService.issueForBooking(booking, QrSettlementMode.RELEASE_HELD)
                    .credential().getId();
        });

        List<Attempt<QrSettlementService.SettlementResult>> attempts =
                race(THREADS, () -> inTransaction(() -> {
                    User scanner = userRepository.findById(session.coachUserId()).orElseThrow();
                    return settlementService.consumeAndSettle(credentialId, scanner);
                }));

        assertThat(successes(attempts))
                .as("one scan settles; the rest lose the race")
                .isEqualTo(1);
        assertThat(attempts.stream().filter(a -> !a.succeeded()))
                .allSatisfy(a -> assertThat(rootCause(a.error()))
                        .isInstanceOf(QrSettlementService.LostRaceException.class));

        QrCredential credential = credentialRepository.findById(credentialId).orElseThrow();
        assertThat(credential.getStatus()).isEqualTo(QrStatus.USED);
        assertThat(credential.getUseCount())
                .as("above 1 would be the guard having failed")
                .isEqualTo(1);

        // Since 2026-09-16 the scan moves no money: it stays in admin credit
        // until admin sends it (QrPayoutIT covers sending it exactly once).
        Payment payment = paymentRepository.findById(session.paymentId()).orElseThrow();
        assertThat(payment.getSettlementStatus()).isEqualTo(SettlementStatus.HELD);
        assertThat(fixtures.coachBalance(session.coachProfileId())).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);
    }

    /** The transaction proxy wraps what the service threw; unwrap to it. */
    private static Throwable rootCause(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }
}
