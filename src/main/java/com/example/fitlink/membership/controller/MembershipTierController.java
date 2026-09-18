package com.example.fitlink.membership.controller;

import jakarta.validation.Valid;
import com.example.fitlink.membership.dto.MembershipDtos.CreateMembershipTierRequest;
import com.example.fitlink.membership.dto.MembershipDtos.MembershipTierResponse;
import com.example.fitlink.membership.service.MembershipTierService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class MembershipTierController {

    private final MembershipTierService membershipTierService;
    private final com.example.fitlink.common.util.Discoverability discoverability;

    @PostMapping("/api/gyms/{gymId}/membership-tiers")
    public ResponseEntity<MembershipTierResponse> create(
            @PathVariable Long gymId, @Valid @RequestBody CreateMembershipTierRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(membershipTierService.create(gymId, request));
    }

    @GetMapping("/api/gyms/{gymId}/membership-tiers")
    public ResponseEntity<List<MembershipTierResponse>> listForGym(@PathVariable Long gymId) {
        discoverability.requireVisibleGym(gymId);
        return ResponseEntity.ok(membershipTierService.listForGym(gymId));
    }

    @PatchMapping("/api/membership-tiers/{membershipTierId}/deactivate")
    public ResponseEntity<MembershipTierResponse> deactivate(@PathVariable Long membershipTierId) {
        return ResponseEntity.ok(membershipTierService.deactivate(membershipTierId));
    }

    @DeleteMapping("/api/membership-tiers/{membershipTierId}")
    public ResponseEntity<Void> delete(@PathVariable Long membershipTierId) {
        membershipTierService.delete(membershipTierId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/api/membership-tiers/{membershipTierId}/activate")
    public ResponseEntity<MembershipTierResponse> activate(@PathVariable Long membershipTierId) {
        return ResponseEntity.ok(membershipTierService.activate(membershipTierId));
    }
}
