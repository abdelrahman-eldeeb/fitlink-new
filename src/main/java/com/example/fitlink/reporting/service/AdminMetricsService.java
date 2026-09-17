package com.example.fitlink.reporting.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.penalty.model.PenaltyCharge;
import com.example.fitlink.penalty.repository.PenaltyChargeRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.reporting.dto.ReportingDtos.AdminPlatformMetricsResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.TopCoachResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.TopGymResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.TopPerformersResponse;
import com.example.fitlink.reporting.model.ReportPeriod;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.service.ClassRegistrationServiceImpl;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** US-32a/US-32b — platform-wide health metrics and coach/gym rankings. */
@Service
@RequiredArgsConstructor
public class AdminMetricsService {

    private final UserRepository userRepository;
    private final PaymentRepository paymentRepository;
    private final ClientPackageRepository clientPackageRepository;
    private final ClientMembershipRepository clientMembershipRepository;
    private final PenaltyChargeRepository penaltyChargeRepository;
    private final BookingRepository bookingRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final com.example.fitlink.admin.repository.DisputeRepository disputeRepository;

    @Transactional(readOnly = true)
    public AdminPlatformMetricsResponse getPlatformMetrics(ReportPeriod period) {
        LocalDateTime since = period.since();

        BigDecimal paymentRevenue = paymentRepository.findCompletedSince(since).stream()
                .map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        // Unconfirmed cash isn't revenue — see the note in GymRevenueService.
        // Applied here too so the platform total and the per-gym reports that
        // roll up into it can't disagree.
        BigDecimal packageRevenue = clientPackageRepository.findAllSince(since).stream()
                .filter(AdminMetricsService::isSettled)
                .map(ClientPackage::getPricePaid).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal membershipRevenue = clientMembershipRepository.findAll().stream()
                .filter(m -> !m.getPurchasedAt().isBefore(since))
                .filter(AdminMetricsService::isSettled)
                .map(ClientMembership::getPricePaid).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal penaltyRevenue = penaltyChargeRepository.findAllPaidSince(since).stream()
                .map(PenaltyCharge::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalRevenue = paymentRevenue.add(packageRevenue).add(membershipRevenue).add(penaltyRevenue);

        List<User> allUsers = userRepository.findAll();
        int activeUsers = (int) allUsers.stream().filter(u -> u.getStatus() == UserStatus.ACTIVE).count();

        List<Booking> periodBookings = bookingRepository.findAllSince(since);
        int completedVolume = (int) periodBookings.stream().filter(b -> b.getStatus() == BookingStatus.COMPLETED).count();
        int cancelledVolume = (int) periodBookings.stream().filter(b -> b.getStatus() == BookingStatus.CANCELLED).count();

        return new AdminPlatformMetricsResponse(
                totalRevenue, activeUsers, allUsers.size(),
                periodBookings.size(), completedVolume, cancelledVolume
        );
    }

    @Transactional(readOnly = true)
    public TopPerformersResponse getTopPerformers() {
        LocalDateTime allTime = ReportPeriod.ALL.since();

        List<CoachProfile> approvedCoaches = coachProfileRepository.findByApprovalStatus(ApprovalStatus.APPROVED);
        Map<Long, BigDecimal> coachRevenue = new HashMap<>();
        for (CoachProfile c : approvedCoaches) {
            BigDecimal sessionRev = paymentRepository.findCompletedByCoachIdSince(c.getId(), allTime).stream()
                    .map(Payment::getCoachPayoutAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal packageRev = clientPackageRepository.findByCoachIdSince(c.getId(), allTime).stream()
                    .filter(AdminMetricsService::isSettled)
                    .map(ClientPackage::getPricePaid).reduce(BigDecimal.ZERO, BigDecimal::add);
            coachRevenue.put(c.getId(), sessionRev.add(packageRev));
        }

        List<TopCoachResponse> topCoachesByRevenue = approvedCoaches.stream()
                .map(c -> toCoachResponse(c, coachRevenue))
                .sorted((a, b) -> b.revenue().compareTo(a.revenue()))
                .limit(10).toList();

        List<TopCoachResponse> topCoachesByRating = approvedCoaches.stream()
                .filter(c -> c.getRatingCount() != null && c.getRatingCount() > 0)
                .map(c -> toCoachResponse(c, coachRevenue))
                .sorted((a, b) -> b.averageRating().compareTo(a.averageRating()))
                .limit(10).toList();

        List<Gym> approvedGyms = gymRepository.findByApprovalStatus(ApprovalStatus.APPROVED);
        Map<Long, BigDecimal> gymRevenue = new HashMap<>();
        for (Gym g : approvedGyms) {
            // Net of dispute refunds, like the sessions below (whose refunds
            // come off the payout column) — see GymRevenueService.netOfRefund.
            Map<Long, BigDecimal> refunded = GymRevenueService.refundedByMembership(
                    disputeRepository.findMembershipRefundsByGymId(g.getId()));
            BigDecimal membershipRev = clientMembershipRepository.findByGymId(g.getId()).stream()
                    .filter(AdminMetricsService::isSettled)
                    .map(m -> GymRevenueService.netOfRefund(m, refunded)).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal classRev = classRegistrationRepository.findByGymId(g.getId()).stream()
                    .filter(r -> r.getStatus() != RegistrationStatus.CANCELLED && r.getStatus() != RegistrationStatus.FULL)
                    .filter(AdminMetricsService::isSettled)
                    // Counted in membershipRev already — see GymRevenueService.
                    .filter(r -> r.getClientMembership() == null)
                    .map(ClassRegistrationServiceImpl::amountDue)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal penaltyRev = penaltyChargeRepository.findPaidByGymIdSince(g.getId(), allTime).stream()
                    .map(PenaltyCharge::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal payoutRev = paymentRepository.findCompletedByGymIdSince(g.getId(), allTime).stream()
                    .map(Payment::getGymPayoutAmount).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            gymRevenue.put(g.getId(), membershipRev.add(classRev).add(penaltyRev).add(payoutRev));
        }

        List<TopGymResponse> topGymsByRevenue = approvedGyms.stream()
                .map(g -> toGymResponse(g, gymRevenue))
                .sorted((a, b) -> b.revenue().compareTo(a.revenue()))
                .limit(10).toList();

        List<TopGymResponse> topGymsByRating = approvedGyms.stream()
                .filter(g -> g.getRatingCount() != null && g.getRatingCount() > 0)
                .map(g -> toGymResponse(g, gymRevenue))
                .sorted((a, b) -> b.averageRating().compareTo(a.averageRating()))
                .limit(10).toList();

        return new TopPerformersResponse(topCoachesByRevenue, topCoachesByRating, topGymsByRevenue, topGymsByRating);
    }

    /* Three unrelated purchase types carry the same "has the money landed?"
     * flag, so the rule is spelled once per type rather than once per call. */

    private static boolean isSettled(ClientPackage p) {
        return p.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED;
    }

    private static boolean isSettled(ClientMembership m) {
        return m.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED;
    }

    private static boolean isSettled(ClassRegistration r) {
        return r.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED;
    }

    private TopCoachResponse toCoachResponse(CoachProfile c, Map<Long, BigDecimal> revenueByCoach) {
        return new TopCoachResponse(
                c.getId(), c.getUser().getFullName(),
                revenueByCoach.getOrDefault(c.getId(), BigDecimal.ZERO),
                c.getAverageRating(), c.getRatingCount()
        );
    }

    private TopGymResponse toGymResponse(Gym g, Map<Long, BigDecimal> revenueByGym) {
        return new TopGymResponse(
                g.getId(), g.getBusinessName(),
                revenueByGym.getOrDefault(g.getId(), BigDecimal.ZERO),
                g.getAverageRating(), g.getRatingCount()
        );
    }
}
