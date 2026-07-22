package com.example.fitlink.pkg.controller;

import com.example.fitlink.pkg.dto.PackageDtos.ClientPackageResponse;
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

    /** US-16a — simulated payment. */
    @PostMapping("/api/client-packages/purchase")
    public ResponseEntity<ClientPackageResponse> purchase(@RequestBody PurchasePackageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(clientPackageService.purchase(request));
    }

    @GetMapping("/api/clients/{clientProfileId}/packages")
    public ResponseEntity<List<ClientPackageResponse>> list(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(clientPackageService.listForClient(clientProfileId));
    }
}
