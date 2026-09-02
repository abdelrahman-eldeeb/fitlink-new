package com.example.fitlink.penalty.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentPurpose;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.penalty.model.PenaltyCharge;
import com.example.fitlink.penalty.repository.PenaltyChargeRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.sessiontype.service.SessionPricingResolver;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.workout.repository.WorkoutPlanRepository;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.ArgumentMatchers.eq;

/**
 * The penalty ledger: a signed balance, where negative means owed.
 *
 * <h2>The invariant</h2>
 * A late-cancellation penalty is a <em>transfer</em>, not a fine that vanishes
 * into the platform. The client is debited and whoever lost the slot is
 * credited the same amount, so the two balances move in opposite directions by
 * exactly the same figure. If those two ever differ the system is inventing or
 * destroying money, and the notification promising the coach compensation stops
 * being backed by anything — which is precisely the state this code was in
 * before the credit half was added.
 *
 * <h2>Why the sign convention matters</h2>
 * Debt is the negative part of the balance and nothing else. A positive balance
 * is real, spendable credit; there is no separate "owed" column to disagree
 * with it. That is what makes {@code hasUnpaidBalance} a single comparison, and
 * it is also why paying off twice has to be harmless: the second payoff finds a
 * zero balance, owes nothing, and must not write a second payment row against
 * a debt that no longer exists.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PenaltyLedgerTest {

    @Mock private PenaltyChargeRepository penaltyChargeRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private ClientPackageRepository clientPackageRepository;
    @Mock private WorkoutPlanRepository workoutPlanRepository;
    @Mock private SessionPricingResolver sessionPricing;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private CoachProfileRepository coachProfileRepository;
    @Mock private GymRepository gymRepository;
    @Mock private NotificationService notificationService;
    /** Where the balance actually moves since §6v — see the class javadoc. */
    @Mock private com.example.fitlink.payment.service.EarningsCreditService earningsCreditService;
    @InjectMocks private PenaltyServiceImpl penaltyService;

    private ClientProfile client(String balance) {
        return ClientProfile.builder().id(3L)
                .user(User.builder().id(31L).build())
                .creditBalance(new BigDecimal(balance)).build();
    }

    private CoachProfile coach(String balance) {
        return CoachProfile.builder().id(1L)
                .user(User.builder().id(11L).build())
                .creditBalance(new BigDecimal(balance)).build();
    }

    /** Inside the two-hour window, so a cancellation is penalised. */
    private Booking lateBooking(CoachProfile coach, ClientProfile client, String price) {
        return Booking.builder().id(11L).coach(coach).client(client)
                .price(new BigDecimal(price))
                .scheduledStart(LocalDateTime.now().plusMinutes(30))
                .build();
    }

    @Nested
    @DisplayName("a penalty is a transfer")
    class Transfer {

        @Test
        @DisplayName("THE INVARIANT: the client loses exactly what the coach gains")
        void clientLossEqualsCoachGain() {
            ClientProfile c = client("0.00");
            CoachProfile co = coach("0.00");

            penaltyService.chargeForLateBookingCancellation(lateBooking(co, c, "200.00"));

            // 50% of 200 — the rate is a constant on the service.
            ArgumentCaptor<BigDecimal> out = ArgumentCaptor.forClass(BigDecimal.class);
            ArgumentCaptor<BigDecimal> in  = ArgumentCaptor.forClass(BigDecimal.class);
            verify(earningsCreditService).moveClient(eq(c), out.capture());
            verify(earningsCreditService).moveCoach(eq(co), in.capture());

            assertThat(out.getValue()).isEqualByComparingTo(new BigDecimal("-100.00"));
            assertThat(in.getValue()).isEqualByComparingTo(new BigDecimal("100.00"));
            assertThat(out.getValue().add(in.getValue()))
                    .as("a transfer must sum to zero across the two parties")
                    .isEqualByComparingTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("it stacks: two penalties leave the client twice as far down")
        void penaltiesAccumulate() {
            ClientProfile c = client("0.00");
            CoachProfile co = coach("0.00");

            penaltyService.chargeForLateBookingCancellation(lateBooking(co, c, "200.00"));
            penaltyService.chargeForLateBookingCancellation(lateBooking(co, c, "200.00"));

            // Two charges, so two equal movements each way. That they ADD UP on
            // the row is the database's job and is asserted in BalanceLostUpdateIT.
            //
            // Compared by value, not with eq(): BigDecimal.equals is
            // scale-sensitive and the rate multiply produces -100.0000, which is
            // the same number as -100.00 and a different object.
            ArgumentCaptor<BigDecimal> out = ArgumentCaptor.forClass(BigDecimal.class);
            ArgumentCaptor<BigDecimal> in  = ArgumentCaptor.forClass(BigDecimal.class);
            verify(earningsCreditService, times(2)).moveClient(eq(c), out.capture());
            verify(earningsCreditService, times(2)).moveCoach(eq(co), in.capture());

            assertThat(out.getAllValues())
                    .allSatisfy(v -> assertThat(v).isEqualByComparingTo(new BigDecimal("-100.00")));
            assertThat(in.getAllValues())
                    .allSatisfy(v -> assertThat(v).isEqualByComparingTo(new BigDecimal("100.00")));
        }

        @Test
        @DisplayName("an existing positive balance absorbs the penalty rather than being ignored")
        void positiveBalanceAbsorbsIt() {
            ClientProfile c = client("150.00");
            CoachProfile co = coach("0.00");
            // The service no longer does the arithmetic, so stand in for the
            // database and apply it, then let hasUnpaidBalance read the result.
            doAnswer(inv -> {
                c.setCreditBalance(c.getCreditBalance().add(inv.getArgument(1)));
                return null;
            }).when(earningsCreditService).moveClient(eq(c), any());
            when(clientProfileRepository.findById(3L)).thenReturn(Optional.of(c));

            penaltyService.chargeForLateBookingCancellation(lateBooking(co, c, "200.00"));

            assertThat(c.getCreditBalance()).isEqualByComparingTo(new BigDecimal("50.00"));
            assertThat(penaltyService.hasUnpaidBalance(3L))
                    .as("150 absorbed a 100 penalty, so 50 is left and nothing is owed")
                    .isFalse();
        }
    }

    @Nested
    @DisplayName("when no penalty is due")
    class NotCharged {

        @Test
        @DisplayName("cancelling outside the window costs nothing")
        void outsideWindowIsFree() {
            ClientProfile c = client("0.00");
            CoachProfile co = coach("0.00");
            Booking early = Booking.builder().id(11L).coach(co).client(c)
                    .price(new BigDecimal("200.00"))
                    .scheduledStart(LocalDateTime.now().plusDays(2))
                    .build();

            penaltyService.chargeForLateBookingCancellation(early);

            verify(earningsCreditService, never()).moveClient(any(), any());
            verify(earningsCreditService, never()).moveCoach(any(), any());
        }

        @Test
        @DisplayName("a package-funded session is exempt — there is no fee to take a cut of")
        void packageBookingExempt() {
            ClientProfile c = client("0.00");
            CoachProfile co = coach("0.00");
            Booking b = lateBooking(co, c, "200.00");
            b.setClientPackage(ClientPackage.builder().id(7L).build());

            penaltyService.chargeForLateBookingCancellation(b);

            verify(earningsCreditService, never()).moveClient(any(), any());
        }

        @Test
        @DisplayName("a membership-funded session is exempt for the same reason")
        void membershipBookingExempt() {
            ClientProfile c = client("0.00");
            CoachProfile co = coach("0.00");
            Booking b = lateBooking(co, c, "200.00");
            b.setClientMembership(ClientMembership.builder().id(9L).build());

            penaltyService.chargeForLateBookingCancellation(b);

            verify(earningsCreditService, never()).moveClient(any(), any());
        }

        @Test
        @DisplayName("a zero-price session cannot be penalised")
        void zeroPriceIsFree() {
            ClientProfile c = client("0.00");
            CoachProfile co = coach("0.00");

            penaltyService.chargeForLateBookingCancellation(lateBooking(co, c, "0.00"));

            verify(earningsCreditService, never()).moveClient(any(), any());
        }
    }

    @Nested
    @DisplayName("paying a debt off")
    class PayOff {

        private void stubClient(ClientProfile c) {
            // payOff/redeem take the row lock now, so stub the locked lookup too.
            when(clientProfileRepository.findById(3L)).thenReturn(Optional.of(c));
            when(clientProfileRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(c));
            when(penaltyChargeRepository.findByClientIdAndPaidFalse(3L))
                    .thenReturn(List.of(PenaltyCharge.builder().id(1L).paid(false).build()));
        }

        @Test
        @DisplayName("the debt clears, the balance floors at zero, and a payment is recorded")
        void payOffClearsDebt() {
            ClientProfile c = client("-100.00");
            stubClient(c);

            var response = penaltyService.payOff(3L, "txn-1");

            assertThat(c.getCreditBalance()).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(response.balance()).isEqualByComparingTo(BigDecimal.ZERO);

            ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
            verify(paymentRepository).save(saved.capture());
            assertThat(saved.getValue().getPurpose()).isEqualTo(PaymentPurpose.PENALTY);
            assertThat(saved.getValue().getAmount())
                    .as("the recorded payment must be the debt that was actually owed")
                    .isEqualByComparingTo(new BigDecimal("100.00"));
        }

        @Test
        @DisplayName("THE ONE THAT MATTERS: paying off twice does not charge twice")
        void duplicatePayOffChargesNothing() {
            ClientProfile c = client("-100.00");
            stubClient(c);

            penaltyService.payOff(3L, "txn-1");
            penaltyService.payOff(3L, "txn-2");

            assertThat(c.getCreditBalance()).isEqualByComparingTo(BigDecimal.ZERO);
            verify(paymentRepository, org.mockito.Mockito.times(1)).save(any(Payment.class));
        }

        @Test
        @DisplayName("paying off with nothing owed records no payment at all")
        void payOffWithNoDebtRecordsNothing() {
            ClientProfile c = client("0.00");
            stubClient(c);

            penaltyService.payOff(3L, "txn-1");

            verify(paymentRepository, never()).save(any(Payment.class));
        }

        @Test
        @DisplayName("a positive balance is not confiscated by paying off")
        void positiveBalanceSurvives() {
            ClientProfile c = client("250.00");
            stubClient(c);

            penaltyService.payOff(3L, "txn-1");

            assertThat(c.getCreditBalance())
                    .as("real, spendable credit must not be zeroed by a payoff")
                    .isEqualByComparingTo(new BigDecimal("250.00"));
            verify(paymentRepository, never()).save(any(Payment.class));
        }
    }

    @Nested
    @DisplayName("what counts as owing")
    class Owing {

        @Test
        @DisplayName("only a negative balance is a debt")
        void negativeIsDebt() {
            when(clientProfileRepository.findById(3L)).thenReturn(Optional.of(client("-0.01")));
            when(clientProfileRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(client("-0.01")));
            assertThat(penaltyService.hasUnpaidBalance(3L)).isTrue();
        }

        @Test
        @DisplayName("zero is not a debt")
        void zeroIsNotDebt() {
            when(clientProfileRepository.findById(3L)).thenReturn(Optional.of(client("0.00")));
            when(clientProfileRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(client("0.00")));
            assertThat(penaltyService.hasUnpaidBalance(3L)).isFalse();
        }

        @Test
        @DisplayName("a coach can owe too, and it is read off the same signed balance")
        void coachCanOwe() {
            when(coachProfileRepository.findById(1L)).thenReturn(Optional.of(coach("-50.00")));
            when(coachProfileRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(coach("-50.00")));
            assertThat(penaltyService.coachHasUnpaidBalance(1L)).isTrue();
        }

        @Test
        @DisplayName("a gym can owe too")
        void gymCanOwe() {
            when(gymRepository.findById(5L)).thenReturn(Optional.of(
                    Gym.builder().id(5L).creditBalance(new BigDecimal("-25.00")).build()));
            assertThat(penaltyService.gymHasUnpaidBalance(5L)).isTrue();
        }
    }
}
