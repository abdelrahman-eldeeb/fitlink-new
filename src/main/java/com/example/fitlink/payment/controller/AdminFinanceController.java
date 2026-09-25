package com.example.fitlink.payment.controller;

import com.example.fitlink.payment.dto.FinanceDtos.FinanceSummary;
import com.example.fitlink.payment.dto.FinanceDtos.TransactionPage;
import com.example.fitlink.payment.dto.FinanceDtos.TransactionRow;
import com.example.fitlink.payment.service.AdminFinanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Admin → Finance. Under {@code /api/admin/**}: ADMIN by route rule in
 * SecurityConfig, no other role reaches it. Read only.
 */
@RestController
@RequestMapping("/api/admin/finance")
@RequiredArgsConstructor
public class AdminFinanceController {

    private final AdminFinanceService financeService;

    @GetMapping("/transactions")
    public ResponseEntity<TransactionPage> transactions(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long clientProfileId,
            @RequestParam(required = false) Long coachProfileId,
            @RequestParam(required = false) Long gymId,
            @RequestParam(required = false) Long sourceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(financeService.list(new AdminFinanceService.Filter(type, source, status,
                clientProfileId, coachProfileId, gymId, sourceId, from, to, q), page, size));
    }

    /** Every movement for one booking, class place, package or membership. */
    @GetMapping("/sources/{source}/{sourceId}")
    public ResponseEntity<List<TransactionRow>> forSource(@PathVariable String source, @PathVariable Long sourceId) {
        return ResponseEntity.ok(financeService.forSource(source, sourceId));
    }

    @GetMapping("/summary")
    public ResponseEntity<FinanceSummary> summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(financeService.summary(from, to));
    }

    @GetMapping("/packages")
    public ResponseEntity<List<com.example.fitlink.payment.dto.FinanceDtos.PackagePurchaseRow>> packages(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(financeService.packages(q, page, size));
    }

    @GetMapping("/memberships")
    public ResponseEntity<List<com.example.fitlink.payment.dto.FinanceDtos.MembershipPurchaseRow>> memberships(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(financeService.memberships(q, page, size));
    }
}
