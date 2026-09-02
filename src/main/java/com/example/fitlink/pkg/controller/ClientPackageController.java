package com.example.fitlink.pkg.controller;

import jakarta.validation.Valid;
import com.example.fitlink.pkg.dto.PackageDtos.AssignPackageCoachRequest;
import com.example.fitlink.pkg.dto.PackageDtos.ClientPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageClientResponse;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.service.ClientPackageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ClientPackageController {

    private final ClientPackageService clientPackageService;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    /** US-16a — simulated payment. */
    /** Same as the membership purchase: no path variable, so the buyer was
     *  whoever the body claimed until this pinned it to the session. */
    @PostMapping("/api/client-packages/purchase")
    public ResponseEntity<ClientPackageResponse> purchase(@Valid @RequestBody PurchasePackageRequest request) {
        Long client = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        return ResponseEntity.status(HttpStatus.CREATED).body(clientPackageService.purchase(
                new PurchasePackageRequest(client, request.coachPackageId(), request.promoCode(),
                        request.randomCoach(), request.paymentMethod())));
    }

    @GetMapping("/api/clients/{clientProfileId}/packages")
    public ResponseEntity<List<ClientPackageResponse>> list(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(clientPackageService.listForClient(clientProfileId));
    }

    @GetMapping("/api/coaches/{coachProfileId}/package-clients")
    public ResponseEntity<List<CoachPackageClientResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(clientPackageService.listForCoach(coachProfileId));
    }

    @GetMapping("/api/gyms/{gymId}/package-assignments/pending")
    public ResponseEntity<List<ClientPackageResponse>> listPendingAssignments(@PathVariable Long gymId) {
        return ResponseEntity.ok(clientPackageService.listPendingAssignmentsForGym(gymId));
    }

    /** Cash purchases awaiting this coach's confirmation that they were paid. */
    @GetMapping("/api/coaches/{coachProfileId}/package-payments/pending")
    public ResponseEntity<List<ClientPackageResponse>> pendingPaymentsForCoach(
            @PathVariable Long coachProfileId) {
        return ResponseEntity.ok(clientPackageService.listPendingPaymentsForCoach(coachProfileId));
    }

    /** Same, for a gym settling cash on behalf of its affiliated coaches. */
    @GetMapping("/api/gyms/{gymId}/package-payments/pending")
    public ResponseEntity<List<ClientPackageResponse>> pendingPaymentsForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(clientPackageService.listPendingPaymentsForGym(gymId));
    }

    @PatchMapping("/api/client-packages/{clientPackageId}/payment/confirm")
    public ResponseEntity<ClientPackageResponse> confirmPayment(@PathVariable Long clientPackageId) {
        return ResponseEntity.ok(clientPackageService.confirmPayment(clientPackageId));
    }

    @PatchMapping("/api/client-packages/{clientPackageId}/payment/reject")
    public ResponseEntity<ClientPackageResponse> rejectPayment(@PathVariable Long clientPackageId) {
        return ResponseEntity.ok(clientPackageService.rejectPayment(clientPackageId));
    }

    @PatchMapping("/api/client-packages/{clientPackageId}/assign-coach")
    public ResponseEntity<ClientPackageResponse> assignCoach(
            @PathVariable Long clientPackageId, @Valid @RequestBody AssignPackageCoachRequest request) {
        return ResponseEntity.ok(clientPackageService.assignCoach(clientPackageId, request.coachPackageId()));
    }
}
