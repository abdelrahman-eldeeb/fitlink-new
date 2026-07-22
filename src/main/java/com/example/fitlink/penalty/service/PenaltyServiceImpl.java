package com.example.fitlink.penalty.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.common.util.CancellationWindow;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyBalanceResponse;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyChargeResponse;
import com.example.fitlink.penalty.model.PenaltyCharge;
import com.example.fitlink.penalty.repository.PenaltyChargeRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** US-22a/US-22b. */
@Service
@RequiredArgsConstructor
public class PenaltyServiceImpl implements PenaltyService {

    /** US-22a — one named constant so the rate is a one-line change later. */
    static final BigDecimal PENALTY_RATE = new BigDecimal("0.50");

    private final PenaltyChargeRepository penaltyChargeRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final NotificationService notificationService;

    @Override
    @Transactional
    public void chargeForLateBookingCancellation(Booking booking) {
        if (!CancellationWindow.isWithinPenaltyWindow(booking.getScheduledStart())) return;

        CoachProfile coach = booking.getCoach();
        charge(booking.getClient(), booking.getPrice(), booking, null, coach, null);

        notificationService.notify(coach.getUser().getId(), "Late cancellation",
                "A client cancelled a session with you within 2 hours of the start time. "
                        + "A penalty fee has been charged to compensate you.");
    }

    @Override
    @Transactional
    public void chargeForLateClassCancellation(ClassRegistration registration) {
        ClassSchedule schedule = registration.getClassSchedule();
        LocalDateTime classStart = LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime());
        if (!CancellationWindow.isWithinPenaltyWindow(classStart)) return;

        BigDecimal price = schedule.getPriceEgp() != null ? schedule.getPriceEgp() : BigDecimal.ZERO;
        Gym gym = schedule.getGym();
        charge(registration.getClient(), price, null, registration, null, gym);

        notificationService.notify(gym.getManager().getId(), "Late cancellation",
                "A client cancelled a class registration within 2 hours of the start time. "
                        + "A penalty fee has been charged to compensate your gym.");
    }

    private void charge(ClientProfile client, BigDecimal price, Booking booking,
                         ClassRegistration registration, CoachProfile coach, Gym gym) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) return;

        BigDecimal amount = price.multiply(PENALTY_RATE);
        client.setPenaltyBalance(client.getPenaltyBalance().add(amount));
        clientProfileRepository.save(client);

        penaltyChargeRepository.save(PenaltyCharge.builder()
                .client(client)
                .booking(booking)
                .classRegistration(registration)
                .coach(coach)
                .gym(gym)
                .amount(amount)
                .build());

        notificationService.notify(client.getUser().getId(), "Late cancellation fee",
                "You cancelled within 2 hours of the start time, so a penalty fee of EGP "
                        + amount + " was added to your account.");
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasUnpaidBalance(Long clientProfileId) {
        return findClient(clientProfileId).getPenaltyBalance().compareTo(BigDecimal.ZERO) > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public PenaltyBalanceResponse getBalance(Long clientProfileId) {
        return new PenaltyBalanceResponse(findClient(clientProfileId).getPenaltyBalance());
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyChargeResponse> listForClient(Long clientProfileId) {
        return penaltyChargeRepository.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public PenaltyBalanceResponse payOff(Long clientProfileId) {
        ClientProfile client = findClient(clientProfileId);
        List<PenaltyCharge> unpaid = penaltyChargeRepository.findByClientIdAndPaidFalse(clientProfileId);
        LocalDateTime now = LocalDateTime.now();
        unpaid.forEach(c -> { c.setPaid(true); c.setPaidAt(now); });
        penaltyChargeRepository.saveAll(unpaid);

        client.setPenaltyBalance(BigDecimal.ZERO);
        clientProfileRepository.save(client);
        return new PenaltyBalanceResponse(BigDecimal.ZERO);
    }

    private ClientProfile findClient(Long clientProfileId) {
        return clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
    }

    private PenaltyChargeResponse toResponse(PenaltyCharge c) {
        return new PenaltyChargeResponse(
                c.getId(),
                c.getBooking() != null ? c.getBooking().getId() : null,
                c.getClassRegistration() != null ? c.getClassRegistration().getId() : null,
                c.getCoach() != null ? c.getCoach().getUser().getFullName() : null,
                c.getGym() != null ? c.getGym().getBusinessName() : null,
                c.getAmount(),
                c.getPaid(),
                c.getCreatedAt(),
                c.getPaidAt()
        );
    }
}
