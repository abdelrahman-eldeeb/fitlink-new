package com.example.fitlink.token.service;

import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.token.model.TokenPackage;
import com.example.fitlink.token.model.TokenSettings;
import com.example.fitlink.token.repository.TokenPackageRepository;
import com.example.fitlink.token.repository.TokenSettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * What a Token is worth and what the Token store sells — admin's to change,
 * without a frontend release (phase_bu). The app reads both from here; nothing
 * in the frontend knows a price.
 */
@Service
@RequiredArgsConstructor
public class TokenSettingsService {

    /** Upper bounds that stop a typo from selling a million Tokens. */
    static final BigDecimal MAX_TOKEN_VALUE = new BigDecimal("100000.00");
    static final int MAX_PACKAGE_TOKENS = 100_000;
    static final BigDecimal MAX_PACKAGE_PRICE = new BigDecimal("10000000.00");

    private final TokenSettingsRepository settings;
    private final TokenPackageRepository packages;
    private final AuditLog auditLog;

    /** Only used when the settings row is missing — a database the migration
     *  seeded has it. */
    @Value("${fitlink.tokens.default-value-egp:100.00}")
    private BigDecimal defaultValue;

    /** The value a Token bought or granted now is locked at. */
    @Transactional(readOnly = true)
    public BigDecimal currentValue() {
        return settings.findById(TokenSettings.SINGLETON_ID)
                .map(TokenSettings::getTokenValueEgp)
                .orElse(defaultValue);
    }

    @Transactional(readOnly = true)
    public TokenSettings current() {
        return settings.findById(TokenSettings.SINGLETON_ID).orElseGet(() -> TokenSettings.builder()
                .id(TokenSettings.SINGLETON_ID).tokenValueEgp(defaultValue).updatedAt(LocalDateTime.now()).build());
    }

    /** Changes the value from now on. Tokens already held keep theirs. */
    @Transactional
    public TokenSettings updateValue(BigDecimal value, Long adminUserId) {
        BigDecimal v = requireMoney(value, "Token value", MAX_TOKEN_VALUE);
        settings.ensure(v);
        TokenSettings row = settings.findById(TokenSettings.SINGLETON_ID).orElseThrow();
        BigDecimal previous = row.getTokenValueEgp();
        row.setTokenValueEgp(v);
        row.setUpdatedAt(LocalDateTime.now());
        row.setUpdatedBy(adminUserId);
        settings.save(row);
        auditLog.record("tokens.value.changed", "adminUserId", adminUserId,
                "previous", previous, "value", v);
        return row;
    }

    // ── the store ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TokenPackage> activePackages() {
        return packages.findByIsActiveTrueOrderBySortOrderAscIdAsc();
    }

    @Transactional(readOnly = true)
    public List<TokenPackage> allPackages() {
        return packages.findAllByOrderBySortOrderAscIdAsc();
    }

    @Transactional(readOnly = true)
    public TokenPackage requireActivePackage(Long id) {
        TokenPackage p = packages.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Token package not found: " + id));
        if (!Boolean.TRUE.equals(p.getIsActive())) {
            throw new com.example.fitlink.common.exception.ConflictException("This Token package is no longer sold.");
        }
        return p;
    }

    @Transactional
    public TokenPackage createPackage(Integer tokens, BigDecimal priceEgp, Boolean active, Integer sortOrder,
                                      Long adminUserId) {
        LocalDateTime now = LocalDateTime.now();
        TokenPackage p = packages.save(TokenPackage.builder()
                .tokens(requireTokens(tokens))
                .priceEgp(requireMoney(priceEgp, "Price", MAX_PACKAGE_PRICE))
                .isActive(active == null || active)
                .sortOrder(sortOrder == null ? tokens : sortOrder)
                .createdAt(now)
                .updatedAt(now)
                .build());
        auditLog.record("tokens.package.created", "adminUserId", adminUserId, "packageId", p.getId(),
                "tokens", p.getTokens(), "priceEgp", p.getPriceEgp());
        return p;
    }

    /**
     * A package's Tokens and price can change; purchases already started keep
     * what they were started with (TokenPurchase copies both).
     */
    @Transactional
    public TokenPackage updatePackage(Long id, Integer tokens, BigDecimal priceEgp, Boolean active,
                                      Integer sortOrder, Long adminUserId) {
        TokenPackage p = packages.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Token package not found: " + id));
        if (tokens != null) p.setTokens(requireTokens(tokens));
        if (priceEgp != null) p.setPriceEgp(requireMoney(priceEgp, "Price", MAX_PACKAGE_PRICE));
        if (active != null) p.setIsActive(active);
        if (sortOrder != null) p.setSortOrder(sortOrder);
        p.setUpdatedAt(LocalDateTime.now());
        packages.save(p);
        auditLog.record("tokens.package.updated", "adminUserId", adminUserId, "packageId", p.getId(),
                "tokens", p.getTokens(), "priceEgp", p.getPriceEgp(), "active", p.getIsActive());
        return p;
    }

    private static int requireTokens(Integer tokens) {
        if (tokens == null || tokens <= 0 || tokens > MAX_PACKAGE_TOKENS) {
            throw new BadRequestException("Tokens must be between 1 and " + MAX_PACKAGE_TOKENS + ".");
        }
        return tokens;
    }

    private static BigDecimal requireMoney(BigDecimal value, String what, BigDecimal max) {
        if (value == null || value.signum() <= 0 || value.compareTo(max) > 0) {
            throw new BadRequestException(what + " must be more than 0 and at most " + max + " EGP.");
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw new BadRequestException(what + " can have at most two decimal places.");
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }
}
