package com.example.fitlink.qr.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.membership.service.ClientMembershipService;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.CashPaymentService;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrPurpose;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What a package scan takes, and when.
 *
 * <h2>The rule (owner decision, 2026-09-12)</h2>
 * A session comes off a session-count package only when a code is scanned —
 * the package pass for a walk-in, or a booked session's own code. Completion no
 * longer takes one; a booking completed unscanned takes nothing.
 *
 * <h2>Once versus every time</h2>
 * The pass is scanned at every visit, so settlement runs many times for one
 * purchase. Settling the purchase — confirming cash — and the purchase points
 * happen on the first scan only. Held card money is not moved by any scan: admin
 * sends it (QrPayoutService, owner decision 2026-09-16). The session and the
 * visit points happen on every scan.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QrPackageSettlementTest {

    private static final Long PACKAGE_ID = 61L;
    private static final Long CLIENT_PROFILE = 2L;

    @Mock private QrCredentialService credentialService;
    @Mock private QrCredentialRepository credentialRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private PaymentService paymentService;
    @Mock private CashPaymentService cashPaymentService;
    @Mock private ClientPackageService clientPackageService;
    @Mock private ClientMembershipService clientMembershipService;
    @Mock private ClientMembershipRepository clientMembershipRepository;
    @Mock private EarningsCreditService earningsCreditService;
    @Mock private LoyaltyPointsService loyaltyPointsService;
    @Mock private com.example.fitlink.booking.repository.BookingRepository bookingRepository;
    @Mock private com.example.fitlink.pkg.service.PackageVisitService packageVisitService;

    @InjectMocks private QrSettlementService settlement;

    private static CoachProfile coach() {
        return CoachProfile.builder().id(1L).user(User.builder().id(11L).build()).build();
    }

    private static ClientProfile client() {
        return ClientProfile.builder().id(CLIENT_PROFILE).user(User.builder().id(31L).build()).build();
    }

    private static ClientPackage pkg(PaymentConfirmationStatus payment) {
        return ClientPackage.builder().id(PACKAGE_ID).client(client()).coach(coach())
                .sessionsRemaining(4).pricePaid(new BigDecimal("800.00"))
                .paymentConfirmationStatus(payment).build();
    }

    private static QrCredential packagePass(ClientPackage pkg, QrSettlementMode mode) {
        return QrCredential.builder().purpose(QrPurpose.PACKAGE).clientPackage(pkg)
                .settlementMode(mode).build();
    }

    private void paymentIs(SettlementStatus status) {
        Payment payment = mock(Payment.class);
        when(payment.getSettlementStatus()).thenReturn(status);
        when(paymentRepository.findByClientPackageId(PACKAGE_ID)).thenReturn(Optional.of(payment));
        when(paymentService.releaseHeldPayment(any(), any(), any())).thenReturn(new BigDecimal("720.00"));
    }

    @Nested
    @DisplayName("a walk-in scan of the package pass")
    class WalkIn {

        @Test
        @DisplayName("records a visit at every scan and takes no session (phase_bs: the coach's completion does)")
        void everyScanRecordsAVisitAndTakesNoSession() {
            paymentIs(SettlementStatus.RELEASED);
            when(credentialRepository.countUsedByClientPackageId(PACKAGE_ID)).thenReturn(3L);
            ClientPackage pkg = pkg(PaymentConfirmationStatus.CONFIRMED);

            settlement.settle(packagePass(pkg, QrSettlementMode.RELEASE_HELD));
            settlement.settle(packagePass(pkg, QrSettlementMode.RELEASE_HELD));

            verify(clientPackageService, never()).consumeSessionIfApplicable(any());
            verify(packageVisitService, times(2)).recordScan(org.mockito.ArgumentMatchers.eq(pkg), any(), any(),
                    org.mockito.ArgumentMatchers.anyInt());
            verify(loyaltyPointsService, times(2)).awardForCompletedBooking(CLIENT_PROFILE);
        }

        @Test
        @DisplayName("the first scan earns the purchase points even when admin already sent the money")
        void firstScanAfterAdminSentStillEarnsPurchasePoints() {
            paymentIs(SettlementStatus.RELEASED);
            when(credentialRepository.countUsedByClientPackageId(PACKAGE_ID)).thenReturn(1L);

            settlement.settle(packagePass(pkg(PaymentConfirmationStatus.CONFIRMED), QrSettlementMode.RELEASE_HELD));

            verify(loyaltyPointsService).awardForPackagePurchase(CLIENT_PROFILE);
        }

        @Test
        @DisplayName("the first scan earns the purchase points but leaves the card money for admin to send")
        void firstScanEarnsPointsButMovesNoMoney() {
            paymentIs(SettlementStatus.HELD);
            when(credentialRepository.countUsedByClientPackageId(PACKAGE_ID)).thenReturn(1L);

            var result = settlement.settle(
                    packagePass(pkg(PaymentConfirmationStatus.CONFIRMED), QrSettlementMode.RELEASE_HELD));

            verify(paymentService, never()).releaseHeldPayment(any(), any(), any());
            verify(earningsCreditService, never()).creditCoach(any(), any(), any());
            verify(loyaltyPointsService).awardForPackagePurchase(CLIENT_PROFILE);
            org.assertj.core.api.Assertions.assertThat(result.settled()).isEqualByComparingTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("a second visit before admin sends the money earns no purchase points again")
        void secondVisitWhileHeldIsNotFirst() {
            paymentIs(SettlementStatus.HELD);
            when(credentialRepository.countUsedByClientPackageId(PACKAGE_ID)).thenReturn(2L);

            settlement.settle(packagePass(pkg(PaymentConfirmationStatus.CONFIRMED), QrSettlementMode.RELEASE_HELD));

            verify(loyaltyPointsService, never()).awardForPackagePurchase(any());
            verify(clientPackageService, never()).consumeSessionIfApplicable(any());
        }

        @Test
        @DisplayName("later scans settle nothing more and earn no purchase points again")
        void laterScansDoNotSettleAgain() {
            paymentIs(SettlementStatus.RELEASED);
            when(credentialRepository.countUsedByClientPackageId(PACKAGE_ID)).thenReturn(3L);

            settlement.settle(packagePass(pkg(PaymentConfirmationStatus.CONFIRMED), QrSettlementMode.RELEASE_HELD));

            verify(paymentService, never()).releaseHeldPayment(any(), any(), any());
            verify(loyaltyPointsService, never()).awardForPackagePurchase(any());
            verify(clientPackageService, never()).consumeSessionIfApplicable(any());
        }

        @Test
        @DisplayName("the first scan of a cash package confirms the cash")
        void firstCashScanConfirms() {
            settlement.settle(packagePass(pkg(PaymentConfirmationStatus.PENDING), QrSettlementMode.CONFIRM_CASH));

            verify(clientPackageService).confirmPayment(PACKAGE_ID);
            verify(loyaltyPointsService).awardForPackagePurchase(CLIENT_PROFILE);
            verify(clientPackageService, never()).consumeSessionIfApplicable(any());
            verify(packageVisitService).recordScan(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
        }

        @Test
        @DisplayName("refused, taking nothing, when every remaining session is booked")
        void refusedWhenAllSessionsAreReserved() {
            when(clientPackageService.requireScannable(PACKAGE_ID))
                    .thenThrow(new ConflictException("Every session left on this package is already booked."));
            ClientPackage pkg = pkg(PaymentConfirmationStatus.CONFIRMED);

            assertThatThrownBy(() -> settlement.settle(packagePass(pkg, QrSettlementMode.RELEASE_HELD)))
                    .isInstanceOf(ConflictException.class);
            verify(clientPackageService, never()).consumeSessionIfApplicable(any());
            verify(loyaltyPointsService, never()).awardForCompletedBooking(any());
        }
    }

    @Nested
    @DisplayName("a booked session's own code")
    class BookedSession {

        private QrCredential sessionCode(ClientPackage pkg) {
            Booking booking = Booking.builder().id(21L).client(client()).coach(coach())
                    .clientPackage(pkg).price(BigDecimal.ZERO).build();
            // Settlement re-reads the booking under its row lock.
            org.mockito.Mockito.when(bookingRepository.findByIdForUpdate(21L))
                    .thenReturn(java.util.Optional.of(booking));
            return QrCredential.builder().purpose(QrPurpose.SESSION).booking(booking)
                    .settlementMode(QrSettlementMode.RELEASE_HELD).build();
        }

        @Test
        @DisplayName("the scan marks it attended and takes no package session — completion does (phase_bs)")
        void scanTakesNoPackageSession() {
            QrCredential code = sessionCode(pkg(PaymentConfirmationStatus.CONFIRMED));
            settlement.settle(code);

            verify(clientPackageService, never()).consumeSessionIfApplicable(any());
            org.assertj.core.api.Assertions.assertThat(code.getBooking().getAttendedAt()).isNotNull();
        }

        @Test
        @DisplayName("a session not bought with a package takes no package session")
        void noPackageNoSession() {
            settlement.settle(sessionCode(null));

            verify(clientPackageService, never()).consumeSessionIfApplicable(any());
        }
    }
}
