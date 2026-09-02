package com.example.fitlink.membership.controller;

import jakarta.validation.Valid;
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
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    /**
     * No path variable, so the guard had nothing to pin and the buyer was
     * whoever the body said — a way to saddle a stranger with a membership
     * purchase in their name. Pinned to the session.
     */
    @PostMapping("/api/client-memberships/purchase")
    public ResponseEntity<ClientMembershipResponse> purchase(@Valid @RequestBody PurchaseMembershipRequest request) {
        Long client = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        return ResponseEntity.status(HttpStatus.CREATED).body(clientMembershipService.purchase(
                new PurchaseMembershipRequest(client, request.membershipTierId(),
                        request.promoCode(), request.paymentMethod())));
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
