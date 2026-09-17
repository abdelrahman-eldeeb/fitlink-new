package com.example.fitlink.penalty.service;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.penalty.repository.PenaltyChargeRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.CoachPackage;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.sessiontype.service.SessionPricingResolver;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.workout.repository.WorkoutPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * An online package session with no workout plan hands its session back — but
 * only one a scan actually took.
 *
 * <h2>Why the guard exists (owner decision, 2026-09-12)</h2>
 * Completion used to take the package session and this gave it back, so the
 * pair netted to zero. Completion no longer takes one; the booking's own scan
 * does. A plan-less session completed unscanned has taken nothing, and handing
 * a session back then would mint one — hidden by the purchased-count cap until
 * the package had been used, which is why nothing would have noticed.
 *
 * <p><b>Verified able to fail.</b> Deleting the {@code existsUsedByBookingId}
 * guard from {@code chargeCoachForMissingOnlinePlan} fails
 * {@code unscannedHandsNothingBack}. Done once, 2026-09-14.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MissingPlanSessionReturnTest {

    private static final Long BOOKING_ID = 21L;
    private static final int PURCHASED = 4;

    @Mock private PenaltyChargeRepository penaltyChargeRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private ClientPackageRepository clientPackageRepository;
    @Mock private WorkoutPlanRepository workoutPlanRepository;
    @Mock private SessionPricingResolver sessionPricing;
    @Mock private EarningsCreditService earningsCreditService;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private CoachProfileRepository coachProfileRepository;
    @Mock private GymRepository gymRepository;
    @Mock private NotificationService notificationService;
    @Mock private QrCredentialRepository qrCredentialRepository;
    @InjectMocks private PenaltyServiceImpl penaltyService;

    @BeforeEach
    void noWorkoutPlan() {
        when(workoutPlanRepository.findByBookingId(BOOKING_ID)).thenReturn(Optional.empty());
    }

    private static ClientPackage sessionPackage(int remaining) {
        CoachPackage bought = CoachPackage.builder().id(7L)
                .packageType(PackageType.SESSION_COUNT).sessionCount(PURCHASED).build();
        return ClientPackage.builder().id(61L).coachPackage(bought)
                .sessionsRemaining(remaining).build();
    }

    private static Booking onlineSession(ClientPackage pkg) {
        return Booking.builder().id(BOOKING_ID)
                .coach(CoachProfile.builder().id(1L).user(User.builder().id(11L).build()).build())
                .client(ClientProfile.builder().id(3L).user(User.builder().id(31L).build()).build())
                .availabilitySlot(AvailabilitySlot.builder().deliveryMode(DeliveryMode.ONLINE).build())
                .clientPackage(pkg)
                .price(BigDecimal.ZERO)
                .build();
    }

    private void scanned(boolean scanned) {
        when(qrCredentialRepository.existsUsedByBookingId(BOOKING_ID)).thenReturn(scanned);
    }

    @Test
    @DisplayName("completed unscanned: nothing was taken, so nothing is handed back — and no money moves instead")
    void unscannedHandsNothingBack() {
        scanned(false);
        ClientPackage pkg = sessionPackage(2);

        penaltyService.chargeCoachForMissingOnlinePlan(onlineSession(pkg));

        assertThat(pkg.getSessionsRemaining()).isEqualTo(2);
        verify(clientPackageRepository, never()).save(any());
        verifyNoInteractions(notificationService);
        // Not falling through to the pay-per-session branch either: a package
        // session is never refunded as money.
        verifyNoInteractions(earningsCreditService, penaltyChargeRepository);
    }

    @Test
    @DisplayName("completed after its scan: the session the scan took comes back")
    void scannedHandsTheSessionBack() {
        scanned(true);
        ClientPackage pkg = sessionPackage(2);

        penaltyService.chargeCoachForMissingOnlinePlan(onlineSession(pkg));

        assertThat(pkg.getSessionsRemaining()).isEqualTo(3);
        verify(clientPackageRepository).save(pkg);
        verifyNoInteractions(earningsCreditService, penaltyChargeRepository);
    }

    @Test
    @DisplayName("a session handed back never lifts a package above what was bought")
    void neverAboveThePurchasedCount() {
        scanned(true);
        ClientPackage pkg = sessionPackage(PURCHASED);

        penaltyService.chargeCoachForMissingOnlinePlan(onlineSession(pkg));

        assertThat(pkg.getSessionsRemaining()).isEqualTo(PURCHASED);
    }
}
