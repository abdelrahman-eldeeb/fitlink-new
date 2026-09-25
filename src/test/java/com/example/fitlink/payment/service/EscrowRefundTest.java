package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.user.model.CoachProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Where a refund's money actually comes from.
 *
 * <p>Regression tests for a live double-funding bug. Under QR settlement a card
 * payment is <em>held</em>: {@code settleOrHold} puts the whole amount in
 * {@code platform_account} and never credits the coach, who only gets paid when
 * the QR is scanned. But {@code reverseSplit} debited the coach and the gym
 * unconditionally, reading {@code coachPayoutAmount} — a column written when the
 * payment is <em>recorded</em>, not when escrow is released. So cancelling an
 * escrowed booking credited the client, drove the coach negative for earnings
 * they had never received, and left the held money sitting in the platform's
 * account funding nothing. The client's refund was paid twice: once by the coach,
 * once by the platform's retained escrow.
 *
 * <p>Observed live on 2026-08-29: a 200 EGP HELD session, coach balance 0.00,
 * coach-cancelled. Client +200, coach -200 (before the separate -100 penalty),
 * and {@code platform_account} untouched at 300.00.
 *
 * <p>{@code reverseSplit} is shared by all three refund paths, and they arrive by
 * different routes with different gym semantics — coach-led (sessions, packages)
 * passes the coach's affiliation, gym-led (classes) passes the schedule's gym —
 * so both routes are covered here. The callers reach further still: admin dispute
 * resolution, the suspension cascade and class deactivation all land in the same
 * method.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EscrowRefundTest {

    private static final BigDecimal FULL = BigDecimal.valueOf(100);
    private static final BigDecimal PRICE = new BigDecimal("200.00");

    @Mock private PaymentRepository paymentRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private PromoRedemptionService promoRedemptionService;
    @Mock private EarningsCreditService earningsCreditService;
    @Mock private com.example.fitlink.common.audit.AuditLog auditLog;
    @Mock private FinancialLedgerService ledger;
    @InjectMocks private PaymentServiceImpl paymentService;

    // ── fixtures ─────────────────────────────────────────────────────────────

    /** An independent coach: no affiliation, so the whole amount is theirs. */
    private CoachProfile independentCoach() {
        return CoachProfile.builder().id(1L).creditBalance(BigDecimal.ZERO).build();
    }

    /** Affiliated on a 30% gym cut, so a 200 payment splits 140 / 60. */
    private CoachProfile affiliatedCoach(Gym gym) {
        return CoachProfile.builder()
                .id(1L)
                .affiliatedGym(gym)
                .gymRevenueSharePercentage(new BigDecimal("30.00"))
                .creditBalance(BigDecimal.ZERO)
                .build();
    }

    private Gym gym() {
        return Gym.builder().id(5L).creditBalance(BigDecimal.ZERO).build();
    }

    private Booking booking(CoachProfile coach) {
        return Booking.builder().id(11L).coach(coach).price(PRICE).build();
    }

    private Payment sessionPayment(Booking booking, SettlementStatus settlement,
                                   BigDecimal coachPayout, BigDecimal gymPayout) {
        return Payment.builder()
                .id(21L)
                .booking(booking)
                .amount(PRICE)
                .coachPayoutAmount(coachPayout)
                .gymPayoutAmount(gymPayout)
                .status(PaymentStatus.COMPLETED)
                .settlementStatus(settlement)
                .build();
    }

    private void stubSessionPayment(Payment payment) {
        when(paymentRepository.findByBookingIdForUpdate(11L)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        // The database's conditional UPDATE: succeeds once, and only while the
        // payment is still releasable.
        java.util.concurrent.atomic.AtomicBoolean claimed =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        when(paymentRepository.claimForRelease(any(), any())).thenAnswer(i ->
                payment.getSettlementStatus() == SettlementStatus.HELD
                        && payment.getStatus() == PaymentStatus.COMPLETED
                        && claimed.compareAndSet(false, true) ? 1 : 0);
    }

    private void verifyNobodyWasDebitedDirectly() {
        verify(earningsCreditService, never())
                .debitCoach(any(), ArgumentMatchers.any(BigDecimal.class), anyString());
        verify(earningsCreditService, never())
                .debitGym(any(), ArgumentMatchers.any(BigDecimal.class), anyString());
    }

    // ── held sessions ────────────────────────────────────────────────────────

    @Nested
    @DisplayName("a HELD session payment — the money is still in escrow")
    class HeldSession {

        @Test
        @DisplayName("refunds out of the platform's escrow, not out of the coach")
        void refundsFromEscrow() {
            CoachProfile coach = independentCoach();
            Booking booking = booking(coach);
            stubSessionPayment(sessionPayment(booking, SettlementStatus.HELD, PRICE, null));

            BigDecimal refund = paymentService.refundPortionOfSessionPayment(booking, FULL);

            assertThat(refund).isEqualByComparingTo(PRICE);
            // The escrow that was actually holding the money gives it back...
            verify(earningsCreditService).debitPlatform(eq(PRICE), anyString());
            // ...and the coach, who was never credited, is left alone.
            verifyNobodyWasDebitedDirectly();
        }

        @Test
        @DisplayName("does not debit an affiliated coach's gym either")
        void refundsFromEscrowWhenAffiliated() {
            Gym gym = gym();
            CoachProfile coach = affiliatedCoach(gym);
            Booking booking = booking(coach);
            stubSessionPayment(sessionPayment(booking, SettlementStatus.HELD,
                    new BigDecimal("140.00"), new BigDecimal("60.00")));

            BigDecimal refund = paymentService.refundPortionOfSessionPayment(booking, FULL);

            assertThat(refund).isEqualByComparingTo(PRICE);
            // One movement of the whole amount, because escrow held one number —
            // settleOrHold deliberately does not hold the split separately.
            verify(earningsCreditService).debitPlatform(eq(PRICE), anyString());
            verifyNobodyWasDebitedDirectly();
        }
    }

    // ── released sessions ────────────────────────────────────────────────────

    @Nested
    @DisplayName("a RELEASED session payment — the money is in the earners' balances")
    class ReleasedSession {

        @Test
        @DisplayName("still comes back off the coach, exactly as before")
        void refundsFromCoach() {
            CoachProfile coach = independentCoach();
            Booking booking = booking(coach);
            stubSessionPayment(sessionPayment(booking, SettlementStatus.RELEASED, PRICE, null));

            BigDecimal refund = paymentService.refundPortionOfSessionPayment(booking, FULL);

            assertThat(refund).isEqualByComparingTo(PRICE);
            verify(earningsCreditService).debitCoach(eq(coach), eq(PRICE), anyString());
            // The platform never held this one, so it must not fund the refund.
            verify(earningsCreditService, never())
                    .debitPlatform(ArgumentMatchers.any(BigDecimal.class), anyString());
        }

        @Test
        @DisplayName("splits the reversal across coach and gym when affiliated")
        void refundsFromCoachAndGym() {
            Gym gym = gym();
            CoachProfile coach = affiliatedCoach(gym);
            Booking booking = booking(coach);
            stubSessionPayment(sessionPayment(booking, SettlementStatus.RELEASED,
                    new BigDecimal("140.00"), new BigDecimal("60.00")));

            BigDecimal refund = paymentService.refundPortionOfSessionPayment(booking, FULL);

            assertThat(refund).isEqualByComparingTo(PRICE);
            verify(earningsCreditService).debitCoach(eq(coach), eq(new BigDecimal("140.00")), anyString());
            verify(earningsCreditService).debitGym(eq(gym), eq(new BigDecimal("60.00")), anyString());
            verify(earningsCreditService, never())
                    .debitPlatform(ArgumentMatchers.any(BigDecimal.class), anyString());
        }
    }

    // ── classes reach the same reversal by the other route ───────────────────

    @Nested
    @DisplayName("a HELD class place — gym-led, so the parties come off the schedule")
    class HeldClass {

        @Test
        @DisplayName("refunds out of escrow rather than off the schedule's gym")
        void refundsFromEscrow() {
            Gym gym = gym();
            CoachProfile coach = CoachProfile.builder()
                    .id(2L).gymRevenueSharePercentage(new BigDecimal("70.00"))
                    .creditBalance(BigDecimal.ZERO).build();
            ClassSchedule schedule = ClassSchedule.builder()
                    .id(31L).gym(gym).coachProfile(coach).build();
            ClassRegistration registration = ClassRegistration.builder()
                    .id(41L).classSchedule(schedule).build();
            Payment payment = Payment.builder()
                    .id(22L)
                    .classRegistration(registration)
                    .amount(PRICE)
                    .coachPayoutAmount(new BigDecimal("60.00"))
                    .gymPayoutAmount(new BigDecimal("140.00"))
                    .status(PaymentStatus.COMPLETED)
                    .settlementStatus(SettlementStatus.HELD)
                    .build();
            when(paymentRepository.findByClassRegistrationIdForUpdate(41L)).thenReturn(Optional.of(payment));
            when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));

            BigDecimal refund = paymentService.refundPortionOfClassPayment(41L, FULL);

            assertThat(refund).isEqualByComparingTo(PRICE);
            verify(earningsCreditService).debitPlatform(eq(PRICE), anyString());
            verifyNobodyWasDebitedDirectly();
        }
    }

    // ── the knock-on: a partial refund before the scan ───────────────────────

    @Nested
    @DisplayName("a partial refund of a HELD payment, then the QR scan")
    class PartialRefundThenRelease {

        @Test
        @DisplayName("releases only what is left, so escrow nets to zero")
        void escrowIsConserved() {
            CoachProfile coach = independentCoach();
            Booking booking = booking(coach);
            Payment payment = sessionPayment(booking, SettlementStatus.HELD, PRICE, null);
            stubSessionPayment(payment);

            // Admin resolves a dispute at 50%.
            BigDecimal refund = paymentService.refundPortionOfSessionPayment(
                    booking, BigDecimal.valueOf(50));
            assertThat(refund).isEqualByComparingTo(new BigDecimal("100.00"));
            verify(earningsCreditService).debitPlatform(eq(new BigDecimal("100.00")), anyString());

            // A partial refund leaves the row COMPLETED and still HELD, so the
            // session can still be attended and scanned.
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
            assertThat(payment.getSettlementStatus()).isEqualTo(SettlementStatus.HELD);

            BigDecimal released = paymentService.releaseHeldPayment(payment, coach, null);

            // `amount` is still 200 — it records what the client was charged.
            // Escrow only has 100 left, and releasing 200 would overdraw it.
            assertThat(payment.getAmount()).isEqualByComparingTo(PRICE);
            assertThat(released).isEqualByComparingTo(new BigDecimal("100.00"));
            verify(earningsCreditService, org.mockito.Mockito.times(2))
                    .debitPlatform(eq(new BigDecimal("100.00")), anyString());
            verify(earningsCreditService).creditCoach(eq(coach), eq(new BigDecimal("100.00")), anyString());
        }

        @Test
        @DisplayName("a fully refunded payment releases nothing at all")
        void fullyRefundedReleasesNothing() {
            CoachProfile coach = independentCoach();
            Booking booking = booking(coach);
            Payment payment = sessionPayment(booking, SettlementStatus.HELD, PRICE, null);
            stubSessionPayment(payment);

            paymentService.refundPortionOfSessionPayment(booking, FULL);
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);

            BigDecimal released = paymentService.releaseHeldPayment(payment, coach, null);

            assertThat(released).isEqualByComparingTo(BigDecimal.ZERO);
            verify(earningsCreditService, never())
                    .creditCoach(any(), ArgumentMatchers.any(BigDecimal.class), anyString());
        }
    }
}
