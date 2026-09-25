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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The one property the money model must never violate: a refund moves money,
 * it does not create or destroy it.
 *
 * <p>Concretely — whatever the client is told they are owed must equal exactly
 * what was taken back off the people who had it. Not approximately, and not
 * "within a piastre": {@code reverseSplit} rounds the client's figure first and
 * derives the gym's share as the <em>remainder</em> rather than rounding it
 * independently, precisely so the two sides cannot drift. A test that only
 * checked one worked example would not notice that guarantee breaking; these
 * sweep the amounts and percentages where rounding actually bites.
 *
 * <p>The cases that matter are not the round ones. 33.33% of 200 is 66.66, and
 * an independently-rounded gym share would leave a piastre unaccounted for —
 * harmless once, a real hole in the ledger over a few thousand disputes. The
 * three-piastre amounts are here for the same reason: they are small enough
 * that a single rounding step is the whole value.
 *
 * <p>Every case is run against both settlement states, because the money comes
 * out of different places — a RELEASED payment is in the coach's and gym's
 * balances, a HELD one is still in escrow — and the invariant has to hold
 * either way. That distinction is what the earlier double-funding bug got
 * wrong; see {@link EscrowRefundTest}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MoneyConservationTest {

    @Mock private PaymentRepository paymentRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private PromoRedemptionService promoRedemptionService;
    @Mock private EarningsCreditService earningsCreditService;
    @Mock private com.example.fitlink.common.audit.AuditLog auditLog;
    @Mock private FinancialLedgerService ledger;
    @InjectMocks private PaymentServiceImpl paymentService;

    private static final Gym GYM = Gym.builder().id(5L).creditBalance(BigDecimal.ZERO).build();

    /** Affiliated on the given gym cut, so the split is non-trivial. */
    private CoachProfile coach(String gymCutPercent) {
        return CoachProfile.builder()
                .id(1L)
                .affiliatedGym(GYM)
                .gymRevenueSharePercentage(new BigDecimal(gymCutPercent))
                .creditBalance(BigDecimal.ZERO)
                .build();
    }

    private Payment payment(CoachProfile coach, Booking booking, String amount,
                            String coachPayout, String gymPayout,
                            SettlementStatus settlement) {
        Payment p = Payment.builder()
                .id(21L)
                .booking(booking)
                .amount(new BigDecimal(amount))
                .coachPayoutAmount(new BigDecimal(coachPayout))
                .gymPayoutAmount(gymPayout == null ? null : new BigDecimal(gymPayout))
                .status(PaymentStatus.COMPLETED)
                .settlementStatus(settlement)
                .build();
        when(paymentRepository.findByBookingIdForUpdate(11L)).thenReturn(Optional.of(p));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        return p;
    }

    private BigDecimal sumCaptured(Class<?> ignored, org.mockito.verification.VerificationMode mode,
                                   java.util.function.Consumer<ArgumentCaptor<BigDecimal>> call) {
        ArgumentCaptor<BigDecimal> captor = ArgumentCaptor.forClass(BigDecimal.class);
        call.accept(captor);
        return captor.getAllValues().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What actually came out of the two provider balances. */
    private BigDecimal takenFromProviders() {
        ArgumentCaptor<BigDecimal> coachCap = ArgumentCaptor.forClass(BigDecimal.class);
        ArgumentCaptor<BigDecimal> gymCap = ArgumentCaptor.forClass(BigDecimal.class);
        verify(earningsCreditService, atLeast(0))
                .debitCoach(any(), coachCap.capture(), anyString());
        verify(earningsCreditService, atLeast(0))
                .debitGym(any(), gymCap.capture(), anyString());
        return java.util.stream.Stream.concat(
                        coachCap.getAllValues().stream(), gymCap.getAllValues().stream())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What actually came out of escrow. */
    private BigDecimal takenFromEscrow() {
        ArgumentCaptor<BigDecimal> cap = ArgumentCaptor.forClass(BigDecimal.class);
        verify(earningsCreditService, atLeast(0)).debitPlatform(cap.capture(), anyString());
        return cap.getAllValues().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Nested
    @DisplayName("a released payment — the money is in the provider balances")
    class Released {

        @ParameterizedTest(name = "{0} at {1}% (gym cut {2}%)")
        @CsvSource({
                // amount, refund %, gym cut — the awkward ones first
                "200.00, 33.33, 30",
                "200.00, 66.67, 30",
                "199.99, 33.33, 30",
                "0.03,   33.33, 30",
                "0.01,   50,    30",
                "100.00, 12.5,  15",
                "250.00, 99.99, 40",
                "200.00, 100,   30",
                "200.00, 1,     30",
                "333.33, 33.33, 33.33",
        })
        @DisplayName("the client is owed exactly what was taken back")
        void conserved(String amount, String percentage, String gymCut) {
            CoachProfile coach = coach(gymCut);
            Booking booking = Booking.builder().id(11L).coach(coach)
                    .price(new BigDecimal(amount)).build();
            // The split as recorded at purchase: gym takes its cut, coach the rest.
            BigDecimal gymPayout = new BigDecimal(amount)
                    .multiply(new BigDecimal(gymCut))
                    .divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
            BigDecimal coachPayout = new BigDecimal(amount).subtract(gymPayout);
            payment(coach, booking, amount, coachPayout.toPlainString(),
                    gymPayout.toPlainString(), SettlementStatus.RELEASED);

            BigDecimal owedToClient = paymentService.refundPortionOfSessionPayment(
                    booking, new BigDecimal(percentage));

            assertThat(takenFromProviders())
                    .as("client is owed %s; providers gave up a different total", owedToClient)
                    .isEqualByComparingTo(owedToClient);
            assertThat(takenFromEscrow())
                    .as("a released payment must not touch escrow")
                    .isEqualByComparingTo(BigDecimal.ZERO);
        }
    }

    @Nested
    @DisplayName("a held payment — the money is still in escrow")
    class Held {

        @ParameterizedTest(name = "{0} at {1}% (gym cut {2}%)")
        @CsvSource({
                "200.00, 33.33, 30",
                "199.99, 66.67, 30",
                "0.03,   33.33, 30",
                "200.00, 100,   30",
                "150.00, 50,    0",
        })
        @DisplayName("the refund comes out of escrow and nowhere else")
        void conservedFromEscrow(String amount, String percentage, String gymCut) {
            CoachProfile coach = coach(gymCut);
            Booking booking = Booking.builder().id(11L).coach(coach)
                    .price(new BigDecimal(amount)).build();
            BigDecimal gymPayout = new BigDecimal(amount)
                    .multiply(new BigDecimal(gymCut))
                    .divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
            BigDecimal coachPayout = new BigDecimal(amount).subtract(gymPayout);
            payment(coach, booking, amount, coachPayout.toPlainString(),
                    gymPayout.toPlainString(), SettlementStatus.HELD);

            BigDecimal owedToClient = paymentService.refundPortionOfSessionPayment(
                    booking, new BigDecimal(percentage));

            assertThat(takenFromEscrow()).isEqualByComparingTo(owedToClient);
            assertThat(takenFromProviders())
                    .as("a held payment must not be taken off people who were never paid")
                    .isEqualByComparingTo(BigDecimal.ZERO);
        }
    }

    @Nested
    @DisplayName("the split columns track what is left")
    class RemainingSplit {

        @Test
        @DisplayName("after a partial refund the columns still sum to what is still owed")
        void columnsTrackRemainder() {
            CoachProfile coach = coach("30");
            Booking booking = Booking.builder().id(11L).coach(coach)
                    .price(new BigDecimal("200.00")).build();
            Payment p = payment(coach, booking, "200.00", "140.00", "60.00",
                    SettlementStatus.RELEASED);

            BigDecimal refunded = paymentService.refundPortionOfSessionPayment(
                    booking, new BigDecimal("25"));

            BigDecimal remaining = p.getCoachPayoutAmount().add(p.getGymPayoutAmount());
            assertThat(remaining)
                    .as("200 less a 25%% refund of %s should leave %s",
                            refunded, new BigDecimal("200.00").subtract(refunded))
                    .isEqualByComparingTo(new BigDecimal("200.00").subtract(refunded));
        }

        @Test
        @DisplayName("amount is what the client was charged and does not move")
        void amountIsImmutable() {
            CoachProfile coach = coach("30");
            Booking booking = Booking.builder().id(11L).coach(coach)
                    .price(new BigDecimal("200.00")).build();
            Payment p = payment(coach, booking, "200.00", "140.00", "60.00",
                    SettlementStatus.RELEASED);

            paymentService.refundPortionOfSessionPayment(booking, new BigDecimal("40"));

            assertThat(p.getAmount())
                    .as("the historical charge is a fact and must survive a refund")
                    .isEqualByComparingTo(new BigDecimal("200.00"));
        }
    }

    @Nested
    @DisplayName("a refund cannot exceed what is left")
    class NoOverRefund {

        @Test
        @DisplayName("refunding twice never gives back more than was paid")
        void twoPartialsCannotExceedTheWhole() {
            CoachProfile coach = coach("30");
            Booking booking = Booking.builder().id(11L).coach(coach)
                    .price(new BigDecimal("200.00")).build();
            payment(coach, booking, "200.00", "140.00", "60.00", SettlementStatus.RELEASED);

            BigDecimal first = paymentService.refundPortionOfSessionPayment(
                    booking, new BigDecimal("80"));
            BigDecimal second = paymentService.refundPortionOfSessionPayment(
                    booking, new BigDecimal("80"));

            assertThat(first.add(second))
                    .as("two 80%% refunds must not return 160%% of the payment")
                    .isLessThanOrEqualTo(new BigDecimal("200.00"));
        }

        @Test
        @DisplayName("a refund after a full refund returns nothing")
        void refundAfterFullRefundIsNothing() {
            CoachProfile coach = coach("30");
            Booking booking = Booking.builder().id(11L).coach(coach)
                    .price(new BigDecimal("200.00")).build();
            payment(coach, booking, "200.00", "140.00", "60.00", SettlementStatus.RELEASED);

            paymentService.refundPortionOfSessionPayment(booking, new BigDecimal("100"));
            BigDecimal second = paymentService.refundPortionOfSessionPayment(
                    booking, new BigDecimal("100"));

            assertThat(second).isEqualByComparingTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("a zero-percent refund moves nothing at all")
        void zeroPercentMovesNothing() {
            CoachProfile coach = coach("30");
            Booking booking = Booking.builder().id(11L).coach(coach)
                    .price(new BigDecimal("200.00")).build();
            payment(coach, booking, "200.00", "140.00", "60.00", SettlementStatus.RELEASED);

            BigDecimal refunded = paymentService.refundPortionOfSessionPayment(
                    booking, BigDecimal.ZERO);

            assertThat(refunded).isEqualByComparingTo(BigDecimal.ZERO);
            verify(earningsCreditService, never()).debitCoach(any(), any(), anyString());
            verify(earningsCreditService, never()).debitGym(any(), any(), anyString());
        }
    }

    @Nested
    @DisplayName("an independent coach — no gym, no split")
    class Independent {

        @Test
        @DisplayName("the whole refund comes off the coach and no gym is touched")
        void wholeRefundFromCoach() {
            CoachProfile coach = CoachProfile.builder()
                    .id(1L).creditBalance(BigDecimal.ZERO).build();
            Booking booking = Booking.builder().id(11L).coach(coach)
                    .price(new BigDecimal("200.00")).build();
            payment(coach, booking, "200.00", "200.00", null, SettlementStatus.RELEASED);

            BigDecimal refunded = paymentService.refundPortionOfSessionPayment(
                    booking, new BigDecimal("50"));

            assertThat(refunded).isEqualByComparingTo(new BigDecimal("100.00"));
            assertThat(takenFromProviders()).isEqualByComparingTo(refunded);
        }
    }
}
