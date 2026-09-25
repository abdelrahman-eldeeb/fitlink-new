package com.example.fitlink.token.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** FitLink Tokens over the wire (phase_bu). Every figure is the server's. */
public final class TokenDtos {

    private TokenDtos() {}

    /** A client's wallet. {@code tokenValueEgp} is what a Token bought now is
     *  worth; {@code valueHeldEgp} is what the Tokens held are worth at the
     *  values they were bought at. */
    public record WalletResponse(int balance, BigDecimal tokenValueEgp, BigDecimal valueHeldEgp) {}

    public record TokenTransactionResponse(
            Long id,
            String type,
            int amount,
            int balanceBefore,
            int balanceAfter,
            BigDecimal egpAmount,
            String referenceType,
            Long referenceId,
            String description,
            LocalDateTime createdAt,
            /** Admin adjustments only: who made it. */
            Long createdByUserId,
            String createdByName
    ) {}

    public record TransactionPage(List<TokenTransactionResponse> items, int page, int size,
                                  boolean hasNext, long total) {}

    public record TokenPackageResponse(
            Long id,
            int tokens,
            BigDecimal priceEgp,
            boolean active,
            int sortOrder,
            /** What the Tokens are worth at today's value — above the price
             *  means the package is a discount. */
            BigDecimal valueEgp
    ) {}

    /** The Token store: today's value and what is on sale. */
    public record TokenStoreResponse(BigDecimal tokenValueEgp, List<TokenPackageResponse> packages) {}

    /** What paying an EGP price with Tokens costs this client — an estimate for
     *  the checkout; the charge is worked out again when they pay. */
    public record QuoteResponse(int required, int available, int missing, boolean affordable) {}

    public record StartPurchaseRequest(@NotNull(message = "Choose a Token package.") Long tokenPackageId) {}

    public record TokenPurchaseResponse(
            Long id,
            int tokens,
            BigDecimal priceEgp,
            BigDecimal unitValueEgp,
            /** PENDING | PAID | FAILED */
            String status,
            String failureReason,
            LocalDateTime createdAt,
            LocalDateTime paidAt
    ) {}

    /** Where to send the client to pay, and the purchase waiting for it. */
    public record CheckoutResponse(String redirectUrl, TokenPurchaseResponse purchase) {}

    // ── admin ────────────────────────────────────────────────────────────────

    public record SettingsResponse(
            BigDecimal tokenValueEgp,
            LocalDateTime updatedAt,
            Long updatedByUserId,
            /** Tokens clients hold right now, and their value at purchase. */
            long tokensOutstanding,
            BigDecimal valueOutstandingEgp
    ) {}

    public record UpdateSettingsRequest(
            @NotNull(message = "Enter what one Token is worth in EGP.") BigDecimal tokenValueEgp) {}

    public record PackageRequest(Integer tokens, BigDecimal priceEgp, Boolean active, Integer sortOrder) {}

    public record ClientWalletRow(Long clientProfileId, String name, String email, int balance) {}

    public record AdminClientWallet(ClientWalletRow client, BigDecimal valueHeldEgp, TransactionPage transactions) {}

    /** {@code amount}: Tokens to add (positive) or remove (negative). */
    public record AdjustmentRequest(
            @NotNull(message = "Enter how many Tokens to add or remove.") Integer amount,
            @NotBlank(message = "A reason is required.")
            @Size(max = 500, message = "The reason can be at most 500 characters.") String reason) {}
}
