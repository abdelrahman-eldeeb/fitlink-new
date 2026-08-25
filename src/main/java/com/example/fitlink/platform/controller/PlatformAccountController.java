package com.example.fitlink.platform.controller;

import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.platform.model.PlatformAccount;
import com.example.fitlink.platform.repository.PlatformAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * Admin's My Credit — the platform's own balance, which is also the escrow the
 * whole QR settlement scheme runs through.
 *
 * <p>Read-only on purpose. Every movement in this balance is a side effect of a
 * payment being taken or a credential being scanned; an endpoint that let an
 * administrator type a number into it would be a way to mint money that leaves
 * no trace in either the payments table or the audit log.
 */
@RestController
@RequiredArgsConstructor
public class PlatformAccountController {

    private final PlatformAccountRepository platformAccountRepository;
    private final com.example.fitlink.payment.repository.PaymentRepository paymentRepository;
    private final com.example.fitlink.membership.repository.ClientMembershipRepository membershipRepository;

    /**
     * @param balance      what is sitting in the holding account right now
     * @param heldPayments how many payments are waiting on a scan — the balance
     *                     is one number, and knowing it is 40 small sessions
     *                     rather than one large one is the difference between
     *                     "normal" and "something is stuck"
     */
    public record PlatformCreditResponse(BigDecimal balance, long heldPayments, long heldMemberships) {}

    @GetMapping("/api/admin/credit")
    @Transactional(readOnly = true)
    public ResponseEntity<PlatformCreditResponse> credit() {
        BigDecimal balance = platformAccountRepository.findSingleton()
                .map(PlatformAccount::getCreditBalance).orElse(BigDecimal.ZERO);
        return ResponseEntity.ok(new PlatformCreditResponse(
                balance,
                paymentRepository.countBySettlementStatus(SettlementStatus.HELD),
                membershipRepository.countBySettlementStatus(SettlementStatus.HELD)));
    }
}
