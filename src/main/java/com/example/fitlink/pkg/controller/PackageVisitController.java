package com.example.fitlink.pkg.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.pkg.dto.PackageDtos.PackageUsageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.PackageVisitResponse;
import com.example.fitlink.pkg.service.PackageVisitService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Walk-ins on package passes (phase_bs). The coach routes sit under
 * /api/coaches/** (COACH, pinned to the caller by OwnershipGuard); the service
 * also refuses a visit that is not this coach's. The usage route is the
 * client's own package, pinned by clientProfileId and clientPackageId.
 */
@RestController
@RequiredArgsConstructor
public class PackageVisitController {

    private final PackageVisitService visitService;

    @GetMapping("/api/coaches/{coachProfileId}/package-visits/pending")
    public ResponseEntity<List<PackageVisitResponse>> pending(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(visitService.pendingForCoach(coachProfileId));
    }

    @PatchMapping("/api/coaches/{coachProfileId}/package-visits/{visitId}/complete")
    public ResponseEntity<PackageVisitResponse> complete(@PathVariable Long coachProfileId,
                                                         @PathVariable Long visitId,
                                                         @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(visitService.complete(coachProfileId, visitId, me.userId()));
    }

    @PatchMapping("/api/coaches/{coachProfileId}/package-visits/{visitId}/cancel")
    public ResponseEntity<PackageVisitResponse> cancel(@PathVariable Long coachProfileId,
                                                       @PathVariable Long visitId) {
        return ResponseEntity.ok(visitService.cancel(coachProfileId, visitId));
    }

    @GetMapping("/api/clients/{clientProfileId}/packages/{clientPackageId}/usage")
    public ResponseEntity<PackageUsageResponse> usage(@PathVariable Long clientProfileId,
                                                      @PathVariable Long clientPackageId) {
        return ResponseEntity.ok(visitService.usage(clientProfileId, clientPackageId));
    }
}
