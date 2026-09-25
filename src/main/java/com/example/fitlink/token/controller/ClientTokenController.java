package com.example.fitlink.token.controller;

import com.example.fitlink.token.dto.TokenDtos.CheckoutResponse;
import com.example.fitlink.token.dto.TokenDtos.QuoteResponse;
import com.example.fitlink.token.dto.TokenDtos.StartPurchaseRequest;
import com.example.fitlink.token.dto.TokenDtos.TokenPurchaseResponse;
import com.example.fitlink.token.dto.TokenDtos.TokenStoreResponse;
import com.example.fitlink.token.dto.TokenDtos.TransactionPage;
import com.example.fitlink.token.dto.TokenDtos.WalletResponse;
import com.example.fitlink.token.service.TokenAccountService;
import com.example.fitlink.token.service.TokenPurchaseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

/**
 * A client's FitLink Tokens (phase_bu). Every path names the client, so
 * OwnershipGuard pins it to the signed-in client; RolePolicy keeps it CLIENT
 * only — unlike most client data, a coach who serves the client does not see
 * their wallet.
 *
 * <p>Nothing here takes a price, a Token amount or a balance from the request:
 * a purchase names a package, and the server reads its Tokens and price.
 */
@RestController
@RequiredArgsConstructor
public class ClientTokenController {

    private final TokenAccountService accounts;
    private final TokenPurchaseService purchases;

    /** The Token store: today's Token value and the packages on sale. */
    @GetMapping("/api/tokens/store")
    public ResponseEntity<TokenStoreResponse> store() {
        return ResponseEntity.ok(accounts.store());
    }

    @GetMapping("/api/clients/{clientProfileId}/tokens")
    public ResponseEntity<WalletResponse> wallet(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(accounts.wallet(clientProfileId));
    }

    @GetMapping("/api/clients/{clientProfileId}/tokens/transactions")
    public ResponseEntity<TransactionPage> transactions(@PathVariable Long clientProfileId,
                                                       @RequestParam(required = false) Integer page,
                                                       @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(accounts.history(clientProfileId, page, size));
    }

    /** What an EGP price would cost in Tokens, for the checkout to show. An
     *  estimate: the purchase itself works it out again from its own price. */
    @GetMapping("/api/clients/{clientProfileId}/tokens/quote")
    public ResponseEntity<QuoteResponse> quote(@PathVariable Long clientProfileId,
                                               @RequestParam BigDecimal amountEgp) {
        return ResponseEntity.ok(accounts.quote(clientProfileId, amountEgp));
    }

    /** Starts a card checkout for a Token package. Nothing is credited here. */
    @PostMapping("/api/clients/{clientProfileId}/tokens/purchases")
    public ResponseEntity<CheckoutResponse> startPurchase(@PathVariable Long clientProfileId,
                                                          @Valid @RequestBody StartPurchaseRequest request) {
        TokenPurchaseService.Checkout checkout = purchases.start(clientProfileId, request.tokenPackageId());
        return ResponseEntity.status(HttpStatus.CREATED).body(new CheckoutResponse(
                checkout.redirectUrl(), TokenAccountService.toResponse(checkout.purchase())));
    }

    /** Back from the card form: the server asks the provider whether the charge
     *  went through, and credits the Tokens once if it did. */
    @PostMapping("/api/clients/{clientProfileId}/tokens/purchases/{purchaseId}/confirm")
    public ResponseEntity<TokenPurchaseResponse> confirmPurchase(@PathVariable Long clientProfileId,
                                                                 @PathVariable Long purchaseId) {
        return ResponseEntity.ok(TokenAccountService.toResponse(purchases.confirm(clientProfileId, purchaseId)));
    }

    @GetMapping("/api/clients/{clientProfileId}/tokens/purchases/{purchaseId}")
    public ResponseEntity<TokenPurchaseResponse> purchase(@PathVariable Long clientProfileId,
                                                          @PathVariable Long purchaseId) {
        return ResponseEntity.ok(TokenAccountService.toResponse(purchases.requireOwn(clientProfileId, purchaseId)));
    }
}
