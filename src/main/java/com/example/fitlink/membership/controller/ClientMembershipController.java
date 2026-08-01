package com.example.fitlink.membership.controller;

import com.example.fitlink.membership.dto.MembershipDtos.ClientMembershipResponse;
import com.example.fitlink.membership.dto.MembershipDtos.GymMembershipPurchaseResponse;
import com.example.fitlink.membership.dto.MembershipDtos.PurchaseMembershipRequest;
import com.example.fitlink.membership.service.ClientMembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ClientMembershipController {

    private final ClientMembershipService clientMembershipService;

    @PostMapping("/api/client-memberships/purchase")
    public ResponseEntity<ClientMembershipResponse> purchase(@RequestBody PurchaseMembershipRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(clientMembershipService.purchase(request));
    }

    /** Cash memberships awaiting this gym's confirmation that they were paid. */
    @GetMapping("/api/gyms/{gymId}/membership-payments/pending")
    public ResponseEntity<List<GymMembershipPurchaseResponse>> pendingPaymentsForGym(
            @PathVariable Long gymId) {
        return ResponseEntity.ok(clientMembershipService.listPendingPaymentsForGym(gymId));
    }

    @PatchMapping("/api/client-memberships/{clientMembershipId}/payment/confirm")
    public ResponseEntity<ClientMembershipResponse> confirmPayment(@PathVariable Long clientMembershipId) {
        return ResponseEntity.ok(clientMembershipService.confirmPayment(clientMembershipId));
    }

    @PatchMapping("/api/client-memberships/{clientMembershipId}/payment/reject")
    public ResponseEntity<ClientMembershipResponse> rejectPayment(@PathVariable Long clientMembershipId) {
        return ResponseEntity.ok(clientMembershipService.rejectPayment(clientMembershipId));
    }

    @GetMapping("/api/clients/{clientProfileId}/memberships")
    public ResponseEntity<List<ClientMembershipResponse>> listForClient(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(clientMembershipService.listForClient(clientProfileId));
    }

    @GetMapping("/api/gyms/{gymId}/membership-purchases")
    public ResponseEntity<List<GymMembershipPurchaseResponse>> listForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(clientMembershipService.listForGym(gymId));
    }
}
