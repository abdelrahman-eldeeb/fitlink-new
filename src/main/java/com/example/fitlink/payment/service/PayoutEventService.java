package com.example.fitlink.payment.service;

import com.example.fitlink.payment.dto.FinanceDtos.PayoutEventPage;
import com.example.fitlink.payment.dto.FinanceDtos.PayoutEventRow;
import com.example.fitlink.payment.model.FinancialSourceType;
import com.example.fitlink.payment.model.PayoutEvent;
import com.example.fitlink.payment.repository.PayoutEventRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The only writer of {@code payout_events} (phase_bt), and its admin reader.
 * Every hold, release and send QrPayoutService makes is written here in the
 * same transaction as the change it records ({@code MANDATORY}), so an action
 * that rolled back leaves no event and an action that committed always has one.
 */
@Service
@RequiredArgsConstructor
public class PayoutEventService {

    private static final int MAX_PAGE = 100;
    private static final java.util.Set<String> STATES = java.util.Set.of("READY", "ON_HOLD", "PAYEE_SUSPENDED",
            "PROCESSING", "SENT", "FAILED", "REFUNDED", "PARTLY_REFUNDED", "LATE_CANCELLATION");

    private final PayoutEventRepository repository;

    @Transactional(propagation = Propagation.MANDATORY)
    public PayoutEvent record(PayoutEvent.PayoutEventBuilder event) {
        return repository.saveAndFlush(event
                .adminUserId(FinancialLedgerService.actorUserId())
                .createdAt(LocalDateTime.now())
                .build());
    }

    /**
     * A send attempt's own row, committed at once whatever the caller's
     * transaction does next: PROCESSING before money moves, FAILED after it
     * rolled back. Inserts only — payout_events has no foreign keys, so this
     * never waits on the payment row the caller holds locked.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PayoutEvent recordAlone(PayoutEvent.PayoutEventBuilder event) {
        return record(event);
    }

    public record Filter(String action, String source, Boolean override, Long paymentId, Long membershipId,
                         String state) {}

    /** Newest first. Unknown filter values are refused, not ignored. */
    @Transactional(readOnly = true)
    public PayoutEventPage list(Filter f, Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? 25 : Math.min(size, MAX_PAGE);
        PayoutEvent.Action action = parse(PayoutEvent.Action.class, f.action(), "action");
        FinancialSourceType source = parse(FinancialSourceType.class, f.source(), "source");
        String state = f.state() == null || f.state().isBlank() ? null : f.state().trim().toUpperCase(Locale.ROOT);
        if (state != null && !STATES.contains(state)) throw new IllegalArgumentException("Unknown state filter.");
        Specification<PayoutEvent> spec = (root, q, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (action != null) where.add(cb.equal(root.get("action"), action));
            if (source != null) where.add(cb.equal(root.get("sourceType"), source));
            if (f.override() != null) where.add(cb.equal(root.get("overridePayout"), f.override()));
            if (f.paymentId() != null) where.add(cb.equal(root.get("paymentId"), f.paymentId()));
            if (f.membershipId() != null) where.add(cb.equal(root.get("clientMembershipId"), f.membershipId()));
            if (state != null) where.add(cb.equal(root.get("newState"), state));
            return cb.and(where.toArray(new Predicate[0]));
        };
        Page<PayoutEvent> rows = repository.findAll(spec,
                PageRequest.of(p, s, Sort.by(Sort.Direction.DESC, "id")));
        return new PayoutEventPage(rows.getContent().stream().map(PayoutEventService::toRow).toList(),
                rows.getNumber(), rows.getSize(), rows.getTotalElements());
    }

    private static PayoutEventRow toRow(PayoutEvent e) {
        return new PayoutEventRow(e.getId(), e.getAction().name(), e.isOverridePayout(), e.getSourceType().name(),
                e.getSourceId(), e.getPaymentId(), e.getClientMembershipId(), e.getRecipientType().name(),
                e.getClientProfileId(), e.getCoachProfileId(), e.getGymId(), e.getAmount(),
                e.getPreviousState(), e.getNewState(), e.getSourceStatus(), e.getReason(), e.getFailureReason(),
                e.getAdminUserId(),
                e.getPaymentReference(), e.getPayoutReference(), String.valueOf(e.getCreatedAt()));
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String name) {
        if (value == null || value.isBlank()) return null;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown " + name + " filter.");
        }
    }
}
