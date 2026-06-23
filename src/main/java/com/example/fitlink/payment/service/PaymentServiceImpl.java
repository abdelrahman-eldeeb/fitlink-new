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
import com.example.fitlink.user.model.CoachProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/** US-06 - charges the client for a session. No platform commission split
 *  anymore (the platform earns via subscriptions, not transaction fees) -
 *  the only math here is the optional gym/coach revenue share. */
@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;

    @Override
    @Transactional
    public PaymentResponse pay(InitiatePaymentRequest request) {
        if (paymentRepository.findByBookingId(request.bookingId()).isPresent()) {
            throw new ConflictException("This booking has already been paid for.");
        }

        Booking booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + request.bookingId()));

        BigDecimal amount = booking.getPrice();
        BigDecimal gymPayoutAmount = computeGymPayout(booking.getCoach(), amount);

        // No platform commission - the platform is funded by coach/gym subscriptions.
        // The only split that can happen is coach -> affiliated gym, per their own
        // verbal agreement (gymRevenueSharePercentage), nothing platform-related.
        // In production this is where PaymobClient.charge(...) is called; the
        // transaction id below is its response, persisted as-is.
        Payment payment = paymentRepository.save(Payment.builder()
                .booking(booking)
                .client(booking.getClient())
                .amount(amount)
                .gymPayoutAmount(gymPayoutAmount)
                .paymobTransactionId(request.paymobTransactionId())
                .status(PaymentStatus.COMPLETED)
                .paidAt(LocalDateTime.now())
                .build());

        return toResponse(payment);
    }

    @Override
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
                payment.getStatus().name()
        );
    }
}
