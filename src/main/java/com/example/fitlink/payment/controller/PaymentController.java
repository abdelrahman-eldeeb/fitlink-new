package com.example.fitlink.payment.controller;

import com.example.fitlink.payment.dto.PaymentDtos.PaymentResponse;
import com.example.fitlink.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    // There is deliberately no POST here. A client-called "pay" endpoint used
    // to record a COMPLETED payment on a client-typed transaction id and credit
    // the coach at once, so any client could settle any unpaid booking with
    // money nobody paid (audit 2026-09-18, FL-01). Card money will be recorded
    // from the payment provider's confirmation, never from the client.

    @GetMapping("/booking/{bookingId}")
    public ResponseEntity<PaymentResponse> getByBookingId(@PathVariable Long bookingId) {
        return ResponseEntity.ok(paymentService.getByBookingId(bookingId));
    }
}
