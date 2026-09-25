package com.example.fitlink.token.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.InsufficientTokensException;
import com.example.fitlink.token.model.TokenLot;
import com.example.fitlink.token.model.TokenLotMovement;
import com.example.fitlink.token.model.TokenPurchase;
import com.example.fitlink.token.model.TokenTransaction;
import com.example.fitlink.token.model.TokenTransaction.ReferenceType;
import com.example.fitlink.token.model.TokenTransaction.Type;
import com.example.fitlink.token.repository.TokenLotMovementRepository;
import com.example.fitlink.token.repository.TokenLotRepository;
import com.example.fitlink.token.repository.TokenLotRepository.LotState;
import com.example.fitlink.token.repository.TokenTransactionRepository;
import com.example.fitlink.token.repository.TokenWalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Every movement of FitLink Tokens (phase_bu), and nothing else moves them.
 *
 * <h2>The value of a Token is locked when it is bought</h2>
 * Owner decision 2026-09-25. Tokens arrive in lots — a card purchase, an admin
 * grant — each carrying the Token value in force at the time. A price in EGP is
 * paid by taking Tokens from the oldest lot first, one at a time, until the
 * Tokens taken are worth at least the price; the number taken is the cost. So a
 * 250 EGP session costs 3 Tokens bought at 100 (rounded up, owner decision), and
 * 2 Tokens bought at 125. Raising the Token value later changes what new Tokens
 * are worth, never old ones.
 *
 * <h2>Concurrency</h2>
 * Every method that moves Tokens first locks the client's wallet row
 * ({@code lockBalance}), then reads the lots <em>as they are in the database</em>
 * (projections, never managed entities), then moves them with conditional
 * UPDATEs that refuse to go below zero — and the CHECKs on both tables refuse it
 * again. Two spends of the same Tokens queue on the lock; the second sees what
 * the first left. {@code uq_tt_payment_once} refuses a second Token payment for
 * the same purchase even if two requests got past everything else.
 *
 * <h2>Refunds</h2>
 * A refund of a Token purchase is given back in Tokens, into the lots they came
 * out of (newest-spent first), and is worked out by value: FitLink keeps the
 * fewest Tokens that are still worth what it keeps in EGP, and returns the rest.
 * A full refund returns every Token; a half refund of 3 Tokens bought at 100 for
 * a 250 EGP session keeps 2 (worth 200, covering the 125 kept) and returns 1.
 * Cumulative, so any sequence of partial refunds ends where one full refund
 * would, and returns nothing past it.
 */
@Service
@RequiredArgsConstructor
public class TokenWalletService {

    private final TokenWalletRepository wallets;
    private final TokenLotRepository lots;
    private final TokenTransactionRepository transactions;
    private final TokenLotMovementRepository movements;
    private final TokenSettingsService settings;

    // ── reading ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public int balance(Long clientId) {
        return wallets.balance(clientId).orElse(0);
    }

    /** What the Tokens a client holds are worth, at the values they were bought at. */
    @Transactional(readOnly = true)
    public BigDecimal valueHeld(Long clientId) {
        return lots.valueHeld(clientId).setScale(2, RoundingMode.HALF_UP);
    }

    /** What paying {@code priceEgp} with Tokens would cost this client right now. */
    public record Quote(int required, int available, int missing) {
        public boolean affordable() { return missing == 0; }
    }

    /**
     * Unlocked, so only an estimate for the screen and an early refusal — the
     * figure actually charged is worked out again under the lock by
     * {@link #spend}. Never used to decide anything.
     */
    @Transactional(readOnly = true)
    public Quote quote(Long clientId, BigDecimal priceEgp) {
        int available = balance(clientId);
        if (priceEgp == null || priceEgp.signum() <= 0) return new Quote(0, available, 0);
        Plan plan = plan(lots.openLots(clientId), priceEgp);
        int required = plan.required(settings.currentValue());
        return new Quote(required, available, Math.max(0, required - available));
    }

    /** Refuses early, before anything is written, when the Tokens are plainly short. */
    @Transactional(readOnly = true)
    public void requireAffordable(Long clientId, BigDecimal priceEgp) {
        Quote q = quote(clientId, priceEgp);
        if (!q.affordable()) throw new InsufficientTokensException(q.required(), q.available());
    }

    @Transactional(readOnly = true)
    public Optional<TokenTransaction> paymentFor(ReferenceType type, Long referenceId) {
        return transactions.findByReferenceTypeAndReferenceIdAndType(type, referenceId, Type.PAYMENT);
    }

    /** Was this thing paid for with Tokens? Answered from the Token ledger, not
     *  from any method column, so a refund can never go the wrong way. */
    @Transactional(readOnly = true)
    public boolean paidWithTokens(ReferenceType type, Long referenceId) {
        return referenceId != null
                && transactions.existsByReferenceTypeAndReferenceIdAndType(type, referenceId, Type.PAYMENT);
    }

    // ── spending ─────────────────────────────────────────────────────────────

    public record Spent(int tokens, Long transactionId) {}

    /**
     * Pays {@code priceEgp} with Tokens, inside the caller's transaction (the
     * purchase being paid for is written in the same one, so either both
     * happen or neither does).
     *
     * @param priceEgp   the server's price, after any promo code — never a
     *                   figure from the request
     * @param paymentId  the payment row it paid for (bookings, class places,
     *                   packages), or null
     * @param membershipId the membership it paid for, or null
     * @throws InsufficientTokensException when the Tokens held are worth less
     * @throws ConflictException when this purchase was already paid with Tokens
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Spent spend(Long clientId, BigDecimal priceEgp, ReferenceType type, Long referenceId,
                       Long paymentId, Long membershipId, String description) {
        if (priceEgp == null || priceEgp.signum() <= 0) return new Spent(0, null);
        if (type == null || referenceId == null) throw new IllegalArgumentException("A Token payment needs a reference");

        int before = lock(clientId);
        List<LotState> open = lots.openLots(clientId);
        requireConsistent(clientId, before, open);

        Plan plan = plan(open, priceEgp);
        if (plan.shortEgp().signum() > 0) {
            throw new InsufficientTokensException(plan.required(settings.currentValue()), before);
        }

        for (Take take : plan.takes()) {
            if (lots.take(take.lotId(), take.units()) != 1) {
                throw new IllegalStateException("Token lot " + take.lotId() + " changed under the wallet lock");
            }
        }
        move(clientId, -plan.tokens());

        TokenTransaction row;
        try {
            row = transactions.saveAndFlush(TokenTransaction.builder()
                    .clientProfileId(clientId)
                    .type(Type.PAYMENT)
                    .amount(-plan.tokens())
                    .balanceBefore(before)
                    .balanceAfter(before - plan.tokens())
                    .egpAmount(priceEgp)
                    .referenceType(type)
                    .referenceId(referenceId)
                    .paymentId(paymentId)
                    .clientMembershipId(membershipId)
                    .description(description)
                    .createdAt(LocalDateTime.now())
                    .build());
        } catch (DataIntegrityViolationException alreadyPaid) {
            throw new ConflictException("This has already been paid for with Tokens.");
        }
        saveMovements(row.getId(), plan.takes(), -1);
        return new Spent(plan.tokens(), row.getId());
    }

    // ── refunds ──────────────────────────────────────────────────────────────

    /**
     * Gives back, in Tokens, the part of a Token purchase that {@code egpRefunded}
     * stands for. Inside the caller's transaction, which has just reversed the
     * same EGP out of the payment's split.
     *
     * @return the Tokens returned — zero when the purchase was not paid with
     *         Tokens, was already refunded in full, or the part refunded is
     *         too small to free a whole Token
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int refund(ReferenceType type, Long referenceId, BigDecimal egpRefunded, String description) {
        if (egpRefunded == null || egpRefunded.signum() <= 0) return 0;
        Optional<TokenTransaction> paid = paymentFor(type, referenceId);
        if (paid.isEmpty()) return 0;
        TokenTransaction payment = paid.get();
        Long clientId = payment.getClientProfileId();

        int before = lock(clientId);

        List<TokenTransaction> earlier = transactions.findByReferenceTypeAndReferenceIdAndTypeOrderByIdAsc(
                type, referenceId, Type.REFUND);
        BigDecimal paidEgp = payment.getEgpAmount();
        BigDecimal refundedEgp = earlier.stream().map(TokenTransaction::getEgpAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int refundedTokens = earlier.stream().mapToInt(TokenTransaction::getAmount).sum();
        if (refundedEgp.compareTo(paidEgp) >= 0) return 0;   // nothing left to give back

        BigDecimal egpNow = egpRefunded.min(paidEgp.subtract(refundedEgp));
        BigDecimal egpKept = paidEgp.subtract(refundedEgp).subtract(egpNow);

        // The Tokens spent, in the order they were spent, with the value each
        // was bought at.
        List<TokenLotMovement> spentMoves = movements.findByTransactionIdOrderByIdAsc(payment.getId());
        Map<Long, BigDecimal> value = lots.states(spentMoves.stream().map(TokenLotMovement::getLotId).toList())
                .stream().collect(Collectors.toMap(LotState::getId, LotState::getUnitValueEgp));
        int spent = -payment.getAmount();

        // FitLink keeps the fewest of them, oldest first, still worth what it keeps.
        int keep = 0;
        BigDecimal covered = BigDecimal.ZERO;
        for (TokenLotMovement m : spentMoves) {
            if (covered.compareTo(egpKept) >= 0) break;
            BigDecimal v = value.get(m.getLotId());
            int need = egpKept.subtract(covered).divide(v, 0, RoundingMode.CEILING).intValueExact();
            int take = Math.min(need, -m.getUnits());
            keep += take;
            covered = covered.add(v.multiply(BigDecimal.valueOf(take)));
        }
        int giveNow = Math.max(0, spent - keep - refundedTokens);

        // Back into the lots they came from, newest-spent first, never more
        // into a lot than came out of it for this purchase.
        Map<Long, Integer> alreadyBack = new HashMap<>();
        if (!earlier.isEmpty()) {
            for (TokenLotMovement m : movements.findByTransactionIdIn(
                    earlier.stream().map(TokenTransaction::getId).toList())) {
                alreadyBack.merge(m.getLotId(), m.getUnits(), Integer::sum);
            }
        }
        List<Take> gives = new ArrayList<>();
        int left = giveNow;
        for (int i = spentMoves.size() - 1; i >= 0 && left > 0; i--) {
            TokenLotMovement m = spentMoves.get(i);
            int room = -m.getUnits() - alreadyBack.getOrDefault(m.getLotId(), 0);
            int give = Math.min(room, left);
            if (give <= 0) continue;
            if (lots.giveBack(m.getLotId(), give) != 1) {
                throw new IllegalStateException("Token lot " + m.getLotId() + " cannot take back " + give);
            }
            gives.add(new Take(m.getLotId(), give));
            left -= give;
        }
        int given = giveNow - left;
        if (given > 0) move(clientId, given);

        TokenTransaction row = transactions.saveAndFlush(TokenTransaction.builder()
                .clientProfileId(clientId)
                .type(Type.REFUND)
                .amount(given)
                .balanceBefore(before)
                .balanceAfter(before + given)
                .egpAmount(egpNow)
                .referenceType(type)
                .referenceId(referenceId)
                .paymentId(payment.getPaymentId())
                .clientMembershipId(payment.getClientMembershipId())
                .description(description)
                .createdAt(LocalDateTime.now())
                .build());
        saveMovements(row.getId(), gives, 1);
        return given;
    }

    // ── Tokens coming in ─────────────────────────────────────────────────────

    /** A paid card purchase becomes a lot. Called once, by TokenPurchaseService,
     *  after it won the PENDING → PAID claim. */
    @Transactional(propagation = Propagation.MANDATORY)
    public TokenTransaction creditPurchase(TokenPurchase purchase) {
        Long clientId = purchase.getClientProfileId();
        int before = lock(clientId);
        TokenLot lot = lots.saveAndFlush(TokenLot.builder()
                .clientProfileId(clientId)
                .source(TokenLot.Source.PURCHASE)
                .tokenPurchaseId(purchase.getId())
                .unitsTotal(purchase.getTokens())
                .unitsRemaining(purchase.getTokens())
                .unitValueEgp(purchase.getUnitValueEgp())
                .createdAt(LocalDateTime.now())
                .build());
        move(clientId, purchase.getTokens());
        TokenTransaction row = transactions.saveAndFlush(TokenTransaction.builder()
                .clientProfileId(clientId)
                .type(Type.PURCHASE)
                .amount(purchase.getTokens())
                .balanceBefore(before)
                .balanceAfter(before + purchase.getTokens())
                .egpAmount(purchase.getPriceEgp())
                .referenceType(ReferenceType.TOKEN_PURCHASE)
                .referenceId(purchase.getId())
                .tokenPurchaseId(purchase.getId())
                .description(purchase.getTokens() + " Tokens bought by card")
                .createdAt(LocalDateTime.now())
                .build());
        saveMovements(row.getId(), List.of(new Take(lot.getId(), purchase.getTokens())), 1);
        return row;
    }

    /**
     * Admin's manual adjustment: {@code amount} Tokens in (a new lot at today's
     * value) or out (oldest first). Reason and admin are required — the
     * database refuses the row without them — and the adjustment is the ledger
     * row, so there is no silent way to change a balance.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public TokenTransaction adminAdjust(Long clientId, int amount, String reason, Long adminUserId) {
        if (amount == 0) throw new BadRequestException("An adjustment must add or remove at least one Token.");
        if (reason == null || reason.isBlank()) throw new BadRequestException("A reason is required.");
        if (adminUserId == null) throw new IllegalStateException("An adjustment needs the admin who made it");
        int before = lock(clientId);

        List<Take> moved = new ArrayList<>();
        BigDecimal egp;
        if (amount > 0) {
            BigDecimal value = settings.currentValue();
            TokenLot lot = lots.saveAndFlush(TokenLot.builder()
                    .clientProfileId(clientId)
                    .source(TokenLot.Source.ADMIN_CREDIT)
                    .unitsTotal(amount)
                    .unitsRemaining(amount)
                    .unitValueEgp(value)
                    .createdAt(LocalDateTime.now())
                    .build());
            moved.add(new Take(lot.getId(), amount));
            egp = value.multiply(BigDecimal.valueOf(amount));
        } else {
            int out = -amount;
            if (out > before) {
                throw new ConflictException("This client has only " + before + " Tokens; "
                        + out + " cannot be removed.");
            }
            List<LotState> open = lots.openLots(clientId);
            requireConsistent(clientId, before, open);
            int left = out;
            egp = BigDecimal.ZERO;
            for (LotState l : open) {
                if (left == 0) break;
                int take = Math.min(left, l.getUnitsRemaining());
                if (lots.take(l.getId(), take) != 1) {
                    throw new IllegalStateException("Token lot " + l.getId() + " changed under the wallet lock");
                }
                moved.add(new Take(l.getId(), take));
                egp = egp.add(l.getUnitValueEgp().multiply(BigDecimal.valueOf(take)));
                left -= take;
            }
        }
        move(clientId, amount);
        TokenTransaction row = transactions.saveAndFlush(TokenTransaction.builder()
                .clientProfileId(clientId)
                .type(amount > 0 ? Type.ADMIN_CREDIT : Type.ADMIN_DEBIT)
                .amount(amount)
                .balanceBefore(before)
                .balanceAfter(before + amount)
                .egpAmount(egp)
                .description(reason.trim())
                .createdBy(adminUserId)
                .createdAt(LocalDateTime.now())
                .build());
        saveMovements(row.getId(), moved, amount > 0 ? 1 : -1);
        return row;
    }

    // ── internals ────────────────────────────────────────────────────────────

    private record Take(Long lotId, int units) {}

    /** Which Tokens a price takes, and how much of it they could not cover. */
    private record Plan(List<Take> takes, int tokens, BigDecimal shortEgp) {
        /** Tokens needed in all: those held, plus new ones at today's value for
         *  whatever the held ones leave uncovered. */
        int required(BigDecimal currentValue) {
            if (shortEgp.signum() <= 0) return tokens;
            return tokens + shortEgp.divide(currentValue, 0, RoundingMode.CEILING).intValueExact();
        }
    }

    private static Plan plan(List<LotState> open, BigDecimal priceEgp) {
        BigDecimal remaining = priceEgp;
        List<Take> takes = new ArrayList<>();
        int tokens = 0;
        for (LotState lot : open) {
            if (remaining.signum() <= 0) break;
            BigDecimal v = lot.getUnitValueEgp();
            int need = remaining.divide(v, 0, RoundingMode.CEILING).intValueExact();
            int take = Math.min(need, lot.getUnitsRemaining());
            if (take <= 0) continue;
            takes.add(new Take(lot.getId(), take));
            tokens += take;
            remaining = remaining.subtract(v.multiply(BigDecimal.valueOf(take)));
        }
        return new Plan(takes, tokens, remaining.max(BigDecimal.ZERO));
    }

    /** Creates the wallet on first use, then takes its row lock. */
    private int lock(Long clientId) {
        wallets.ensure(clientId);
        Integer balance = wallets.lockBalance(clientId);
        return balance == null ? 0 : balance;
    }

    private void move(Long clientId, int delta) {
        if (delta == 0) return;
        if (wallets.move(clientId, delta) != 1) {
            throw new IllegalStateException("Token wallet of client " + clientId + " would go below zero");
        }
    }

    /** The balance and the lots are two records of one fact; refuse to move
     *  Tokens if they ever disagree rather than spend on the wrong one. */
    private static void requireConsistent(Long clientId, int balance, List<LotState> open) {
        int inLots = open.stream().mapToInt(LotState::getUnitsRemaining).sum();
        if (inLots != balance) {
            throw new IllegalStateException("Token wallet of client " + clientId + " says " + balance
                    + " but its lots hold " + inLots);
        }
    }

    private void saveMovements(Long transactionId, List<Take> takes, int sign) {
        if (takes.isEmpty()) return;
        movements.saveAll(takes.stream().map(t -> TokenLotMovement.builder()
                .transactionId(transactionId)
                .lotId(t.lotId())
                .units(sign * t.units())
                .build()).toList());
    }
}
