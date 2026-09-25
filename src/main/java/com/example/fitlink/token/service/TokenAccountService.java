package com.example.fitlink.token.service;

import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.TokenNotifier;
import com.example.fitlink.token.dto.TokenDtos.AdminClientWallet;
import com.example.fitlink.token.dto.TokenDtos.ClientWalletRow;
import com.example.fitlink.token.dto.TokenDtos.QuoteResponse;
import com.example.fitlink.token.dto.TokenDtos.SettingsResponse;
import com.example.fitlink.token.dto.TokenDtos.TokenPackageResponse;
import com.example.fitlink.token.dto.TokenDtos.TokenPurchaseResponse;
import com.example.fitlink.token.dto.TokenDtos.TokenStoreResponse;
import com.example.fitlink.token.dto.TokenDtos.TokenTransactionResponse;
import com.example.fitlink.token.dto.TokenDtos.TransactionPage;
import com.example.fitlink.token.dto.TokenDtos.WalletResponse;
import com.example.fitlink.token.model.TokenPackage;
import com.example.fitlink.token.model.TokenPurchase;
import com.example.fitlink.token.model.TokenSettings;
import com.example.fitlink.token.model.TokenTransaction;
import com.example.fitlink.token.repository.TokenLotRepository;
import com.example.fitlink.token.repository.TokenTransactionRepository;
import com.example.fitlink.token.repository.TokenWalletRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * What the client's wallet screen and admin's Token screen read, and admin's
 * manual adjustments (phase_bu). The money logic lives in TokenWalletService;
 * this is the transactional front door and the shaping into responses.
 */
@Service
@RequiredArgsConstructor
public class TokenAccountService {

    private static final int MAX_PAGE_SIZE = 100;

    private final TokenWalletService wallet;
    private final TokenSettingsService settings;
    private final TokenTransactionRepository transactions;
    private final TokenWalletRepository wallets;
    private final TokenLotRepository lots;
    private final UserRepository users;
    private final ClientProfileRepository clientProfiles;
    private final TokenNotifier tokenNotifier;
    private final AuditLog auditLog;

    // ── the client ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public WalletResponse wallet(Long clientId) {
        return new WalletResponse(wallet.balance(clientId), settings.currentValue(), wallet.valueHeld(clientId));
    }

    @Transactional(readOnly = true)
    public TransactionPage history(Long clientId, Integer page, Integer size) {
        return page(transactions.findByClientProfileIdOrderByIdDesc(clientId, pageRequest(page, size)), false);
    }

    @Transactional(readOnly = true)
    public QuoteResponse quote(Long clientId, BigDecimal amountEgp) {
        TokenWalletService.Quote q = wallet.quote(clientId, amountEgp);
        return new QuoteResponse(q.required(), q.available(), q.missing(), q.affordable());
    }

    @Transactional(readOnly = true)
    public TokenStoreResponse store() {
        BigDecimal value = settings.currentValue();
        return new TokenStoreResponse(value,
                settings.activePackages().stream().map(p -> toResponse(p, value)).toList());
    }

    // ── admin ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public SettingsResponse settings() {
        TokenSettings s = settings.current();
        return new SettingsResponse(s.getTokenValueEgp(), s.getUpdatedAt(), s.getUpdatedBy(),
                lots.unitsOutstanding(), lots.valueOutstanding());
    }

    @Transactional(readOnly = true)
    public List<TokenPackageResponse> allPackages() {
        BigDecimal value = settings.currentValue();
        return settings.allPackages().stream().map(p -> toResponse(p, value)).toList();
    }

    @Transactional(readOnly = true)
    public List<ClientWalletRow> searchClients(String q) {
        String like = q == null || q.isBlank() ? "" : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        return wallets.searchClients(like).stream().map(TokenAccountService::toRow).toList();
    }

    @Transactional(readOnly = true)
    public AdminClientWallet clientWallet(Long clientId, Integer page, Integer size) {
        ClientWalletRow row = wallets.clientRow(clientId).map(TokenAccountService::toRow)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientId));
        return new AdminClientWallet(row, wallet.valueHeld(clientId),
                page(transactions.findByClientProfileIdOrderByIdDesc(clientId, pageRequest(page, size)), true));
    }

    @Transactional(readOnly = true)
    public TransactionPage ledger(Long clientId, String type, Integer page, Integer size) {
        TokenTransaction.Type t = null;
        if (type != null && !type.isBlank() && !"ALL".equalsIgnoreCase(type)) {
            try {
                t = TokenTransaction.Type.valueOf(type.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new com.example.fitlink.common.exception.BadRequestException("Unknown type: " + type);
            }
        }
        return page(transactions.search(clientId, t, pageRequest(page, size)), true);
    }

    /** Admin adds or removes Tokens, with a reason — one ledger row, audited,
     *  and the client is told. */
    @Transactional
    public TokenTransactionResponse adjust(Long clientId, int amount, String reason, Long adminUserId) {
        clientProfiles.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientId));
        TokenTransaction row = wallet.adminAdjust(clientId, amount, reason, adminUserId);
        auditLog.record("tokens.adjusted", "clientId", clientId, "amount", amount,
                "balanceBefore", row.getBalanceBefore(), "balanceAfter", row.getBalanceAfter(),
                "adminUserId", adminUserId, "reason", row.getDescription(), "transactionId", row.getId());
        clientProfiles.findById(clientId).ifPresent(c -> {
            if (amount > 0) tokenNotifier.added(c.getUser().getId(), amount, "an adjustment by FitLink: " + row.getDescription());
            else tokenNotifier.removed(c.getUser().getId(), -amount, row.getDescription());
        });
        return toResponses(List.of(row), true).get(0);
    }

    // ── shaping ──────────────────────────────────────────────────────────────

    public static TokenPurchaseResponse toResponse(TokenPurchase p) {
        return new TokenPurchaseResponse(p.getId(), p.getTokens(), p.getPriceEgp(), p.getUnitValueEgp(),
                p.getStatus().name(), p.getFailureReason(), p.getCreatedAt(), p.getPaidAt());
    }

    private static TokenPackageResponse toResponse(TokenPackage p, BigDecimal value) {
        return new TokenPackageResponse(p.getId(), p.getTokens(), p.getPriceEgp(),
                Boolean.TRUE.equals(p.getIsActive()), p.getSortOrder(),
                value.multiply(BigDecimal.valueOf(p.getTokens())));
    }

    private static ClientWalletRow toRow(TokenWalletRepository.ClientWalletRow r) {
        return new ClientWalletRow(r.getClientProfileId(), r.getName(), r.getEmail(),
                r.getBalance() == null ? 0 : r.getBalance());
    }

    private TransactionPage page(Page<TokenTransaction> result, boolean withAdminNames) {
        return new TransactionPage(toResponses(result.getContent(), withAdminNames), result.getNumber(),
                result.getSize(), result.hasNext(), result.getTotalElements());
    }

    /** Admin names in one read; a client's own history never names the admin. */
    private List<TokenTransactionResponse> toResponses(List<TokenTransaction> rows, boolean withAdminNames) {
        Map<Long, String> names = !withAdminNames ? Map.of()
                : users.findAllById(rows.stream().map(TokenTransaction::getCreatedBy).filter(Objects::nonNull)
                        .collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));
        return rows.stream().map(t -> new TokenTransactionResponse(t.getId(), t.getType().name(), t.getAmount(),
                t.getBalanceBefore(), t.getBalanceAfter(), t.getEgpAmount(),
                t.getReferenceType() == null ? null : t.getReferenceType().name(), t.getReferenceId(),
                t.getDescription(), t.getCreatedAt(),
                withAdminNames ? t.getCreatedBy() : null,
                withAdminNames ? names.get(t.getCreatedBy()) : null)).toList();
    }

    private static PageRequest pageRequest(Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? 25 : Math.min(size, MAX_PAGE_SIZE);
        return PageRequest.of(p, s);
    }
}
