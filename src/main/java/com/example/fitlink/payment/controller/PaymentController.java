package com.example.fitlink.payment.controller;

import jakarta.validation.Valid;
import com.example.fitlink.payment.dto.PaymentDtos.InitiatePaymentRequest;
import com.example.fitlink.payment.dto.PaymentDtos.PaymentResponse;
import com.example.fitlink.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    /** US-06 */
    @PostMapping
    public ResponseEntity<PaymentResponse> pay(@Valid @RequestBody InitiatePaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.pay(request));
    }

    @GetMapping("/booking/{bookingId}")
    public ResponseEntity<PaymentResponse> getByBookingId(@PathVariable Long bookingId) {
        return ResponseEntity.ok(paymentService.getByBookingId(bookingId));
    }
}
