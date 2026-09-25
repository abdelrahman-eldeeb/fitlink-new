package com.example.fitlink.token.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.token.dto.TokenDtos.AdjustmentRequest;
import com.example.fitlink.token.dto.TokenDtos.AdminClientWallet;
import com.example.fitlink.token.dto.TokenDtos.ClientWalletRow;
import com.example.fitlink.token.dto.TokenDtos.PackageRequest;
import com.example.fitlink.token.dto.TokenDtos.SettingsResponse;
import com.example.fitlink.token.dto.TokenDtos.TokenPackageResponse;
import com.example.fitlink.token.dto.TokenDtos.TokenTransactionResponse;
import com.example.fitlink.token.dto.TokenDtos.TransactionPage;
import com.example.fitlink.token.dto.TokenDtos.UpdateSettingsRequest;
import com.example.fitlink.token.service.TokenAccountService;
import com.example.fitlink.token.service.TokenSettingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin's Token controls (phase_bu): the Token value, the store's packages, a
 * client's wallet and ledger, and manual adjustments. Under
 * {@code /api/admin/**}, so ADMIN only by route rule. An adjustment needs a
 * reason and records the admin who made it; there is no way to set a balance.
 */
@RestController
@RequestMapping("/api/admin/tokens")
@RequiredArgsConstructor
public class AdminTokenController {

    private final TokenAccountService accounts;
    private final TokenSettingsService settings;

    @GetMapping("/settings")
    public ResponseEntity<SettingsResponse> getSettings() {
        return ResponseEntity.ok(accounts.settings());
    }

    /** Changes the value Tokens bought from now on are locked at. */
    @PutMapping("/settings")
    public ResponseEntity<SettingsResponse> updateSettings(@Valid @RequestBody UpdateSettingsRequest request,
                                                           @AuthenticationPrincipal AuthenticatedUser me) {
        settings.updateValue(request.tokenValueEgp(), me.userId());
        return ResponseEntity.ok(accounts.settings());
    }

    @GetMapping("/packages")
    public ResponseEntity<List<TokenPackageResponse>> packages() {
        return ResponseEntity.ok(accounts.allPackages());
    }

    @PostMapping("/packages")
    public ResponseEntity<List<TokenPackageResponse>> createPackage(@RequestBody PackageRequest request,
                                                                    @AuthenticationPrincipal AuthenticatedUser me) {
        settings.createPackage(request.tokens(), request.priceEgp(), request.active(), request.sortOrder(),
                me.userId());
        return ResponseEntity.status(HttpStatus.CREATED).body(accounts.allPackages());
    }

    @PutMapping("/packages/{packageId}")
    public ResponseEntity<List<TokenPackageResponse>> updatePackage(@PathVariable Long packageId,
                                                                    @RequestBody PackageRequest request,
                                                                    @AuthenticationPrincipal AuthenticatedUser me) {
        settings.updatePackage(packageId, request.tokens(), request.priceEgp(), request.active(),
                request.sortOrder(), me.userId());
        return ResponseEntity.ok(accounts.allPackages());
    }

    /** Clients by name or email, with their balance. */
    @GetMapping("/clients")
    public ResponseEntity<List<ClientWalletRow>> clients(@RequestParam(required = false) String q) {
        return ResponseEntity.ok(accounts.searchClients(q));
    }

    @GetMapping("/clients/{clientProfileId}")
    public ResponseEntity<AdminClientWallet> clientWallet(@PathVariable Long clientProfileId,
                                                          @RequestParam(required = false) Integer page,
                                                          @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(accounts.clientWallet(clientProfileId, page, size));
    }

    /** Adds (positive) or removes (negative) Tokens, with a required reason. */
    @PostMapping("/clients/{clientProfileId}/adjustments")
    public ResponseEntity<TokenTransactionResponse> adjust(@PathVariable Long clientProfileId,
                                                           @Valid @RequestBody AdjustmentRequest request,
                                                           @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(accounts.adjust(clientProfileId, request.amount(), request.reason(), me.userId()));
    }

    /** The whole Token ledger, optionally for one client or one type. */
    @GetMapping("/transactions")
    public ResponseEntity<TransactionPage> ledger(@RequestParam(required = false) Long clientProfileId,
                                                  @RequestParam(required = false) String type,
                                                  @RequestParam(required = false) Integer page,
                                                  @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(accounts.ledger(clientProfileId, type, page, size));
    }
}
