package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.payment.dto.PaymentDtos.InitiatePaymentRequest;
import com.example.fitlink.payment.dto.PaymentDtos.PaymentResponse;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.user.model.CoachProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * US-06 - charges the client the full price; no platform commission (the
 * platform earns via subscriptions, not transaction fees). The only math
 * here is splitting that full amount between coach and gym - the client
 * always pays 100%, the split only decides where that 100% lands.
 */
@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final PromoRedemptionService promoRedemptionService;

    @Override
    @Transactional
    public PaymentResponse pay(InitiatePaymentRequest request) {
        if (paymentRepository.findByBookingId(request.bookingId()).isPresent()) {
            throw new ConflictException("This booking has already been paid for.");
        }

        Booking booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + request.bookingId()));

        BigDecimal amount = booking.getPrice();
        if (request.promoCode() != null && !request.promoCode().isBlank()) {
            amount = promoRedemptionService.redeem(request.promoCode(), booking.getClient().getId(),
                    PromoContextType.BOOKING, booking.getId(), booking.getCoach().getId(), null, amount);
        }
        BigDecimal gymPayoutAmount = computeGymPayout(booking.getCoach(), amount);
        // Coach gets whatever's left after the gym's cut - the full amount
        // if independent (gymPayoutAmount is null, nothing to subtract).
        BigDecimal coachPayoutAmount = gymPayoutAmount == null
                ? amount
                : amount.subtract(gymPayoutAmount);

        // No platform commission - the platform is funded by coach/gym subscriptions.
        // The client's full payment is divided ONLY between coach and gym, per
        // their own verbal agreement (gymRevenueSharePercentage) - nothing ever
        // goes to the platform from this transaction. In production this is
        // where PaymobClient.charge(...) is called; the transaction id below
        // is its response, persisted as-is.
        Payment payment = paymentRepository.save(Payment.builder()
                .booking(booking)
                .client(booking.getClient())
                .amount(amount)
                .gymPayoutAmount(gymPayoutAmount)
                .coachPayoutAmount(coachPayoutAmount)
                .paymobTransactionId(request.paymobTransactionId())
                .status(PaymentStatus.COMPLETED)
                .paidAt(LocalDateTime.now())
                .build());

        return toResponse(payment);
    }

    @Override
    @Transactional
    public void recordSessionPayment(Booking booking) {
        // Prepaid bookings carry a zero price: the money was taken when the
        // package or membership was bought and is already counted there.
        BigDecimal amount = booking.getPrice();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return;
        if (booking.getClientPackage() != null || booking.getClientMembership() != null) return;
        // Idempotent by design: a cash booking can reach confirmation from the
        // gym, the coach, or the auto-confirm sweep, and only one of them can
        // win the unique booking_id.
        if (paymentRepository.findByBookingId(booking.getId()).isPresent()) return;

        BigDecimal gymPayoutAmount = computeGymPayout(booking.getCoach(), amount);
        paymentRepository.save(Payment.builder()
                .booking(booking)
                .client(booking.getClient())
                .amount(amount)
                .gymPayoutAmount(gymPayoutAmount)
                .coachPayoutAmount(gymPayoutAmount == null ? amount : amount.subtract(gymPayoutAmount))
                .status(PaymentStatus.COMPLETED)
                .paidAt(LocalDateTime.now())
                .build());
    }

    @Override
    @Transactional
    public void refundSessionPayment(Booking booking) {
        paymentRepository.findByBookingId(booking.getId())
                .filter(p -> p.getStatus() == PaymentStatus.COMPLETED)
                .ifPresent(p -> {
                    p.setStatus(PaymentStatus.REFUNDED);
                    paymentRepository.save(p);
                });
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getByBookingId(Long bookingId) {
        Payment payment = paymentRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("No payment found for booking: " + bookingId));
        return toResponse(payment);
    }

    /** Null if the coach is independent or has no agreed share - i.e. nothing to split.
     *  BigDecimal (not double) for all money math - doubles lose precision
     *  on decimals in ways that cause real, hard-to-spot accounting bugs.
     *  multiply by percentage, divide by 100 to convert "15.00" into a
     *  fraction of the amount; RoundingMode.HALF_UP rounds 0.5 up, the
     *  standard rounding everyone expects for currency. */
    private BigDecimal computeGymPayout(CoachProfile coach, BigDecimal amount) {
        if (coach.getAffiliatedGym() == null || coach.getGymRevenueSharePercentage() == null) {
            return null;
        }
        return amount
                .multiply(coach.getGymRevenueSharePercentage())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getBooking().getId(),
                payment.getAmount(),
                payment.getGymPayoutAmount(),
                payment.getCoachPayoutAmount(),
                payment.getStatus().name()
        );
    }
}
