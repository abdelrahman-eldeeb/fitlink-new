package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.user.model.CoachProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Releasing escrow: the moment held money becomes spendable.
 *
 * <p>A QR credential is single-use, so in principle release happens once. In
 * principle is not a guarantee — a retried request, a duplicated scan event, or
 * a second code reaching the same payment all have to be safe, because the
 * failure mode is paying the same money out twice. The guard is the
 * {@code settlementStatus} flip, and these pin it.
 *
 * <p>The subtle case is a partial refund arriving <em>before</em> the scan.
 * Escrow then holds less than {@code amount}, because the refund came out of it
 * — so release must hand over the un-refunded remainder, read off the two
 * payout columns, and not {@code amount}. Debiting {@code amount} would take
 * out more than is there and quietly overdraw the platform account.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EscrowReleaseTest {

    @Mock private PaymentRepository paymentRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private PromoRedemptionService promoRedemptionService;
    @Mock private EarningsCreditService earningsCreditService;
    @Mock private com.example.fitlink.common.audit.AuditLog auditLog;
    @Mock private FinancialLedgerService ledger;
    @InjectMocks private PaymentServiceImpl paymentService;

    private static final BigDecimal PRICE = new BigDecimal("200.00");

    private Gym gym() {
        return Gym.builder().id(5L).creditBalance(BigDecimal.ZERO).build();
    }

    private CoachProfile affiliatedCoach(Gym gym) {
        return CoachProfile.builder().id(1L).affiliatedGym(gym)
                .gymRevenueSharePercentage(new BigDecimal("30.00"))
                .creditBalance(BigDecimal.ZERO).build();
    }

    private Payment held(CoachProfile coach, String coachPayout, String gymPayout) {
        Booking booking = Booking.builder().id(11L).coach(coach).price(PRICE).build();
        Payment p = Payment.builder()
                .id(21L).booking(booking).amount(PRICE)
                .coachPayoutAmount(new BigDecimal(coachPayout))
                .gymPayoutAmount(gymPayout == null ? null : new BigDecimal(gymPayout))
                .status(PaymentStatus.COMPLETED)
                .settlementStatus(SettlementStatus.HELD)
                .build();
        when(paymentRepository.findByBookingIdForUpdate(11L)).thenReturn(Optional.of(p));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        stubAtomicClaim(p);
        return p;
    }

    /**
     * Stands in for the database's conditional UPDATE.
     *
     * <p>{@code claimForRelease} succeeds exactly once per row and only while
     * the payment is genuinely releasable — which is what the SQL predicate
     * expresses. Modelling it with a compare-and-set keeps the test honest
     * about where the guarantee comes from: the service is correct *given* an
     * atomic claim, and the claim being atomic is the database's job.
     */
    private void stubAtomicClaim(Payment p) {
        java.util.concurrent.atomic.AtomicBoolean claimed =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        when(paymentRepository.claimForRelease(eq(21L), any())).thenAnswer(i ->
                p.getSettlementStatus() == SettlementStatus.HELD
                        && p.getStatus() == PaymentStatus.COMPLETED
                        && claimed.compareAndSet(false, true) ? 1 : 0);
    }

    private BigDecimal escrowDebited() {
        ArgumentCaptor<BigDecimal> cap = ArgumentCaptor.forClass(BigDecimal.class);
        verify(earningsCreditService, org.mockito.Mockito.atLeast(0))
                .debitPlatform(cap.capture(), anyString());
        return cap.getAllValues().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Nested
    @DisplayName("the ordinary release")
    class Ordinary {

        @Test
        @DisplayName("the whole held amount leaves escrow and reaches both parties")
        void releasesToBothParties() {
            Gym gym = gym();
            CoachProfile coach = affiliatedCoach(gym);
            Payment p = held(coach, "140.00", "60.00");

            BigDecimal released = paymentService.releaseHeldPayment(p, coach, null);

            assertThat(released).isEqualByComparingTo(PRICE);
            assertThat(p.getSettlementStatus()).isEqualTo(SettlementStatus.RELEASED);
            assertThat(p.getReleasedAt()).isNotNull();
            verify(earningsCreditService).debitPlatform(
                    eq(new BigDecimal("200.00")), anyString());
            verify(earningsCreditService).creditCoach(
                    eq(coach), eq(new BigDecimal("140.00")), anyString());
            verify(earningsCreditService).creditGym(
                    eq(gym), eq(new BigDecimal("60.00")), anyString());
        }

        @Test
        @DisplayName("what leaves escrow equals what reaches the parties")
        void escrowOutEqualsPartiesIn() {
            Gym gym = gym();
            CoachProfile coach = affiliatedCoach(gym);
            Payment p = held(coach, "140.00", "60.00");

            BigDecimal released = paymentService.releaseHeldPayment(p, coach, null);

            ArgumentCaptor<BigDecimal> credited = ArgumentCaptor.forClass(BigDecimal.class);
            verify(earningsCreditService).creditCoach(any(), credited.capture(), anyString());
            ArgumentCaptor<BigDecimal> gymCredited = ArgumentCaptor.forClass(BigDecimal.class);
            verify(earningsCreditService).creditGym(any(), gymCredited.capture(), anyString());

            assertThat(credited.getValue().add(gymCredited.getValue()))
                    .isEqualByComparingTo(released);
        }
    }

    @Nested
    @DisplayName("release cannot happen twice")
    class NotTwice {

        @Test
        @DisplayName("THE ONE THAT MATTERS: a second release pays out nothing")
        void secondReleaseIsNoOp() {
            Gym gym = gym();
            CoachProfile coach = affiliatedCoach(gym);
            Payment p = held(coach, "140.00", "60.00");

            BigDecimal first = paymentService.releaseHeldPayment(p, coach, null);
            BigDecimal second = paymentService.releaseHeldPayment(p, coach, null);

            assertThat(first).isEqualByComparingTo(PRICE);
            assertThat(second)
                    .as("a repeated scan must not pay the same money out again")
                    .isEqualByComparingTo(BigDecimal.ZERO);
            verify(earningsCreditService, times(1)).creditCoach(any(), any(), anyString());
            verify(earningsCreditService, times(1)).debitPlatform(any(), anyString());
        }

        @Test
        @DisplayName("an already-released payment is not released again")
        void alreadyReleasedIsNoOp() {
            Gym gym = gym();
            CoachProfile coach = affiliatedCoach(gym);
            Payment p = held(coach, "140.00", "60.00");
            p.setSettlementStatus(SettlementStatus.RELEASED);

            assertThat(paymentService.releaseHeldPayment(p, coach, null))
                    .isEqualByComparingTo(BigDecimal.ZERO);
            verify(earningsCreditService, never()).creditCoach(any(), any(), anyString());
        }

        @Test
        @DisplayName("a null payment releases nothing rather than throwing")
        void nullIsNoOp() {
            assertThat(paymentService.releaseHeldPayment(null, null, null))
                    .isEqualByComparingTo(BigDecimal.ZERO);
        }
    }

    @Nested
    @DisplayName("release after money has already gone back")
    class AfterRefund {

        @Test
        @DisplayName("a fully refunded payment releases nothing — the client has the money")
        void fullyRefundedReleasesNothing() {
            Gym gym = gym();
            CoachProfile coach = affiliatedCoach(gym);
            Payment p = held(coach, "140.00", "60.00");
            p.setStatus(PaymentStatus.REFUNDED);

            assertThat(paymentService.releaseHeldPayment(p, coach, null))
                    .as("refunded before the scan: there is nothing to hand over")
                    .isEqualByComparingTo(BigDecimal.ZERO);
            verify(earningsCreditService, never()).creditCoach(any(), any(), anyString());
            verify(earningsCreditService, never()).debitPlatform(any(), anyString());
        }

        @Test
        @DisplayName("THE SUBTLE ONE: after a partial refund, only the remainder is released")
        void partialRefundThenRelease() {
            Gym gym = gym();
            CoachProfile coach = affiliatedCoach(gym);
            Booking booking = Booking.builder().id(11L).coach(coach).price(PRICE).build();
            Payment p = held(coach, "140.00", "60.00");
            p.setBooking(booking);

            // 25% back to the client first — out of escrow, since it is HELD.
            BigDecimal refunded = paymentService.refundPortionOfSessionPayment(
                    booking, new BigDecimal("25"));
            BigDecimal released = paymentService.releaseHeldPayment(p, coach, null);

            assertThat(refunded).isEqualByComparingTo(new BigDecimal("50.00"));
            assertThat(released)
                    .as("escrow held 200, 50 went back, so 150 is releasable")
                    .isEqualByComparingTo(new BigDecimal("150.00"));
            assertThat(refunded.add(released))
                    .as("escrow must not pay out more than it ever held")
                    .isEqualByComparingTo(PRICE);
            assertThat(escrowDebited())
                    .as("every piastre that left escrow, across both operations")
                    .isEqualByComparingTo(PRICE);
        }
    }
}
