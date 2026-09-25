package com.example.fitlink.payment.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.payment.dto.FinanceDtos.FinanceSummary;
import com.example.fitlink.payment.dto.FinanceDtos.TransactionPage;
import com.example.fitlink.payment.dto.FinanceDtos.TransactionRow;
import com.example.fitlink.payment.model.FinancialSourceType;
import com.example.fitlink.payment.model.FinancialTransaction;
import com.example.fitlink.payment.model.FinancialTransactionType;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.repository.FinancialTransactionRepository;
import com.example.fitlink.platform.repository.PlatformAccountRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Admin → Finance: every movement of money, filterable, and the totals. Read
 * only — money moves through Send money (QrPayoutService) and the refund paths,
 * which write the ledger themselves.
 */
@Service
@RequiredArgsConstructor
public class AdminFinanceService {

    private static final int MAX_PAGE_SIZE = 100;

    private final FinancialTransactionRepository repository;
    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final UserRepository userRepository;
    private final PlatformAccountRepository platformAccountRepository;
    private final com.example.fitlink.qr.service.QrPayoutService payoutService;
    private final com.example.fitlink.pkg.repository.ClientPackageRepository clientPackageRepository;
    private final com.example.fitlink.pkg.repository.PackageVisitRepository packageVisitRepository;
    private final com.example.fitlink.pkg.service.ClientPackageService clientPackageService;
    private final com.example.fitlink.membership.repository.ClientMembershipRepository membershipRepository;
    private final com.example.fitlink.payment.repository.PaymentRepository paymentRepository;
    private final com.example.fitlink.qr.repository.QrCredentialRepository credentialRepository;
    private final com.example.fitlink.token.repository.TokenLotRepository tokenLotRepository;

    /** The filters. Every one optional; {@code q} matches a name or reference. */
    public record Filter(String type, String source, String status, Long clientProfileId, Long coachProfileId,
                         Long gymId, Long sourceId, LocalDate from, LocalDate to, String q) {}

    @Transactional(readOnly = true)
    public TransactionPage list(Filter filter, Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? 25 : Math.min(size, MAX_PAGE_SIZE);
        var result = repository.findAll(spec(filter),
                PageRequest.of(p, s, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new TransactionPage(rows(result.getContent()), p, s, result.hasNext(), result.getTotalElements());
    }

    /** Every movement for one source — "why did this person receive this money?" */
    @Transactional(readOnly = true)
    public List<TransactionRow> forSource(String source, Long sourceId) {
        Filter f = new Filter(null, source, null, null, null, null, sourceId, null, null, null);
        return rows(repository.findAll(spec(f), Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"))));
    }

    @Transactional(readOnly = true)
    public FinanceSummary summary(LocalDate from, LocalDate to) {
        Map<FinancialTransactionType, BigDecimal> totals = new EnumMap<>(FinancialTransactionType.class);
        for (FinancialTransactionType t : FinancialTransactionType.values()) {
            Filter f = new Filter(t.name(), null, PaymentStatus.COMPLETED.name(), null, null, null, null, from, to, null);
            totals.put(t, repository.findAll(spec(f)).stream().map(FinancialTransaction::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
        }
        BigDecimal held = platformAccountRepository.findSingleton()
                .map(a -> a.getCreditBalance()).orElse(BigDecimal.ZERO);
        var queue = payoutService.queue();
        BigDecimal pending = queue.stream().map(r -> r.total() == null ? BigDecimal.ZERO : r.total())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new FinanceSummary(totals.get(FinancialTransactionType.CLIENT_PAYMENT),
                totals.get(FinancialTransactionType.COACH_PAYOUT), totals.get(FinancialTransactionType.GYM_PAYOUT),
                totals.get(FinancialTransactionType.CLIENT_REFUND), held, pending, queue.size(),
                totals.get(FinancialTransactionType.TOKEN_PURCHASE), tokenLotRepository.unitsOutstanding(),
                tokenLotRepository.valueOutstanding());
    }

    // ── packages and memberships (brief §41) ─────────────────────────────────

    @Transactional(readOnly = true)
    public List<com.example.fitlink.payment.dto.FinanceDtos.PackagePurchaseRow> packages(String q, Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? 25 : Math.min(size, MAX_PAGE_SIZE);
        Specification<com.example.fitlink.pkg.model.ClientPackage> spec = (root, query, cb) -> {
            if (q == null || q.isBlank()) return cb.conjunction();
            String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            return cb.or(cb.like(cb.lower(root.get("client").get("user").get("fullName")), like),
                    cb.like(cb.lower(root.get("coach").get("user").get("fullName")), like),
                    cb.like(cb.lower(root.get("coachPackage").get("name")), like));
        };
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        return clientPackageRepository.findAll(spec, PageRequest.of(p, s, Sort.by(Sort.Order.desc("purchasedAt"),
                Sort.Order.desc("id")))).getContent().stream().map(cp -> {
            var payment = paymentRepository.findByClientPackageId(cp.getId()).orElse(null);
            CoachProfile coach = cp.getCoach();
            Gym gym = coach == null ? null : coach.getAffiliatedGym();
            Integer left = cp.getSessionsRemaining();
            Integer bought = left == null ? null : cp.getCoachPackage().getSessionCount();
            var visits = packageVisitRepository.findByClientPackageIdOrderByAttendedAtDesc(cp.getId());
            int points = visits.stream().mapToInt(v -> v.getPointsAwarded() == null ? 0 : v.getPointsAwarded()).sum();
            String confirmation = cp.getPaymentConfirmationStatus().name();
            String activation = switch (cp.getPaymentConfirmationStatus()) {
                case PENDING -> "AWAITING_PAYMENT";
                case REJECTED -> "CANCELLED";
                default -> (cp.getExpiresAt() != null && cp.getExpiresAt().isBefore(now)) ? "EXPIRED"
                        : (left != null && left <= 0) ? "USED_UP" : "ACTIVE";
            };
            return new com.example.fitlink.payment.dto.FinanceDtos.PackagePurchaseRow(cp.getId(),
                    payment == null ? null : payment.getId(), cp.getClient().getUser().getFullName(),
                    cp.getCoachPackage().getName(), cp.getCoachPackage().getPackageType().name(), cp.getPricePaid(),
                    cp.getPaymentMethod() == null ? null : cp.getPaymentMethod().name(), confirmation, activation,
                    cp.getPurchasedAt(), cp.getExpiresAt(), bought,
                    bought == null ? null : Math.max(0, bought - left), left,
                    left == null ? null : (int) clientPackageService.reservedSessions(cp.getId()),
                    coach == null ? null : coach.getUser().getFullName(), gym == null ? null : gym.getBusinessName(),
                    gym == null ? null : coach.getGymRevenueSharePercentage(),
                    payment == null ? null : payment.getCoachPayoutAmount(),
                    payment == null ? null : payment.getGymPayoutAmount(),
                    shareStatus(payment, true, cp.getPaymentConfirmationStatus().name()),
                    shareStatus(payment, false, cp.getPaymentConfirmationStatus().name()),
                    visits.size(), points);
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<com.example.fitlink.payment.dto.FinanceDtos.MembershipPurchaseRow> memberships(String q, Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? 25 : Math.min(size, MAX_PAGE_SIZE);
        Specification<com.example.fitlink.membership.model.ClientMembership> spec = (root, query, cb) -> {
            if (q == null || q.isBlank()) return cb.conjunction();
            String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            return cb.or(cb.like(cb.lower(root.get("client").get("user").get("fullName")), like),
                    cb.like(cb.lower(root.get("gym").get("businessName")), like),
                    cb.like(cb.lower(root.get("membershipTier").get("name")), like));
        };
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        return membershipRepository.findAll(spec, PageRequest.of(p, s, Sort.by(Sort.Order.desc("purchasedAt"),
                Sort.Order.desc("id")))).getContent().stream().map(m -> {
            var tierCoach = m.getMembershipTier().getCoachProfile();
            String activation = switch (m.getPaymentConfirmationStatus()) {
                case PENDING -> "AWAITING_PAYMENT";
                case REJECTED -> "CANCELLED";
                default -> m.getExpiresAt().isBefore(now) ? "EXPIRED"
                        : m.getStartsAt().isAfter(now) ? "NOT_STARTED" : "ACTIVE";
            };
            String payout = switch (m.getPaymentConfirmationStatus()) {
                case PENDING -> "AWAITING_PAYMENT";
                case REJECTED -> "NONE";
                default -> m.getSettlementStatus() == com.example.fitlink.payment.model.SettlementStatus.HELD
                        ? "PENDING"
                        : repository.existsByClientMembershipIdAndType(m.getId(), FinancialTransactionType.GYM_PAYOUT)
                                || m.getReleasedAt() != null ? "SENT" : "DIRECT";
            };
            return new com.example.fitlink.payment.dto.FinanceDtos.MembershipPurchaseRow(m.getId(),
                    m.getClient().getUser().getFullName(), m.getMembershipTier().getName(),
                    m.getGym().getBusinessName(), tierCoach == null ? null : tierCoach.getUser().getFullName(),
                    m.getPricePaid(), m.getPaymentMethod() == null ? null : m.getPaymentMethod().name(),
                    m.getPaymentConfirmationStatus().name(), activation, m.getStartsAt(), m.getExpiresAt(),
                    m.getPricePaid(), payout, credentialRepository.countUsedByClientMembershipId(m.getId()));
        }).toList();
    }

    /** One share's payout status off the payment row. */
    private String shareStatus(com.example.fitlink.payment.model.Payment payment, boolean coachSide, String confirmation) {
        if (payment == null) return "PENDING".equals(confirmation) ? "AWAITING_PAYMENT" : "NONE";
        BigDecimal share = coachSide ? payment.getCoachPayoutAmount() : payment.getGymPayoutAmount();
        if (payment.getStatus() == PaymentStatus.REFUNDED) return "REFUNDED";
        if (share == null || share.signum() <= 0) return "NONE";
        if (payment.getSettlementStatus() == com.example.fitlink.payment.model.SettlementStatus.HELD) {
            return (coachSide ? payment.getCoachReleasedAt() : payment.getGymReleasedAt()) != null ? "SENT" : "PENDING";
        }
        // RELEASED: sent by admin (a ledger row, or released well after it was
        // paid, before the ledger existed), or born released — historical cash,
        // handed straight to the coach or gym.
        if (repository.existsByPaymentIdAndType(payment.getId(), coachSide
                ? FinancialTransactionType.COACH_PAYOUT : FinancialTransactionType.GYM_PAYOUT)) return "SENT";
        boolean releasedLater = payment.getReleasedAt() != null && payment.getPaidAt() != null
                && payment.getReleasedAt().isAfter(payment.getPaidAt().plusSeconds(5));
        return releasedLater ? "SENT" : "DIRECT";
    }

    // ── query ───────────────────────────────────────────────────────────────

    private Specification<FinancialTransaction> spec(Filter f) {
        FinancialTransactionType type = parse(FinancialTransactionType.class, f.type(), "type");
        FinancialSourceType source = parse(FinancialSourceType.class, f.source(), "source");
        PaymentStatus status = parse(PaymentStatus.class, f.status(), "status");
        return (root, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            if (type != null) all.add(cb.equal(root.get("type"), type));
            if (source != null) all.add(cb.equal(root.get("sourceType"), source));
            if (status != null) all.add(cb.equal(root.get("status"), status));
            if (f.clientProfileId() != null) all.add(cb.equal(root.get("clientProfileId"), f.clientProfileId()));
            if (f.coachProfileId() != null) all.add(cb.equal(root.get("coachProfileId"), f.coachProfileId()));
            if (f.gymId() != null) all.add(cb.equal(root.get("gymId"), f.gymId()));
            if (f.sourceId() != null) {
                if (source == null) throw new BadRequestException("sourceId needs source");
                all.add(cb.equal(root.get(switch (source) {
                    case BOOKING -> "bookingId";
                    case CLASS -> "classRegistrationId";
                    case PACKAGE -> "clientPackageId";
                    case MEMBERSHIP -> "clientMembershipId";
                    case TOKENS -> "tokenPurchaseId";
                }), f.sourceId()));
            }
            if (f.from() != null) all.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.from().atStartOfDay()));
            if (f.to() != null) all.add(cb.lessThan(root.get("createdAt"), f.to().plusDays(1).atStartOfDay()));
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().trim().toLowerCase(Locale.ROOT) + "%";
                Subquery<Long> clients = query.subquery(Long.class);
                var c = clients.from(ClientProfile.class);
                clients.select(c.get("id")).where(cb.like(cb.lower(c.get("user").get("fullName")), like));
                Subquery<Long> coaches = query.subquery(Long.class);
                var co = coaches.from(CoachProfile.class);
                coaches.select(co.get("id")).where(cb.like(cb.lower(co.get("user").get("fullName")), like));
                Subquery<Long> gyms = query.subquery(Long.class);
                var g = gyms.from(Gym.class);
                gyms.select(g.get("id")).where(cb.like(cb.lower(g.get("businessName")), like));
                all.add(cb.or(
                        cb.like(cb.lower(root.get("reference")), like),
                        cb.like(cb.lower(cb.coalesce(root.get("paymentReference"), "")), like),
                        root.get("clientProfileId").in(clients),
                        root.get("coachProfileId").in(coaches),
                        root.get("gymId").in(gyms)));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String name) {
        if (value == null || value.isBlank() || "ALL".equalsIgnoreCase(value)) return null;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown " + name + ": " + value);
        }
    }

    // ── rows, names resolved in four batched reads ───────────────────────────

    private List<TransactionRow> rows(List<FinancialTransaction> list) {
        Map<Long, String> clients = names(list, FinancialTransaction::getClientProfileId,
                ids -> clientProfileRepository.findAllById(ids).stream()
                        .collect(Collectors.toMap(ClientProfile::getId, c -> c.getUser().getFullName())));
        Map<Long, String> coaches = names(list, FinancialTransaction::getCoachProfileId,
                ids -> coachProfileRepository.findAllById(ids).stream()
                        .collect(Collectors.toMap(CoachProfile::getId, c -> c.getUser().getFullName())));
        Map<Long, String> gyms = names(list, FinancialTransaction::getGymId,
                ids -> gymRepository.findAllById(ids).stream()
                        .collect(Collectors.toMap(Gym::getId, Gym::getBusinessName)));
        Map<Long, String> users = names(list, FinancialTransaction::getInitiatedByUserId,
                ids -> userRepository.findAllById(ids).stream()
                        .collect(Collectors.toMap(User::getId, User::getFullName)));
        return list.stream().map(t -> {
            Long sourceId = switch (t.getSourceType()) {
                case BOOKING -> t.getBookingId();
                case CLASS -> t.getClassRegistrationId();
                case PACKAGE -> t.getClientPackageId();
                case MEMBERSHIP -> t.getClientMembershipId();
                case TOKENS -> t.getTokenPurchaseId();
            };
            String label = switch (t.getSourceType()) {
                case BOOKING -> "Booking #";
                case CLASS -> "Class place #";
                case PACKAGE -> "Package purchase #";
                case MEMBERSHIP -> "Membership purchase #";
                case TOKENS -> "Token purchase #";
            } + sourceId;
            return new TransactionRow(t.getId(), t.getReference(), t.getType().name(), t.getStatus().name(),
                    t.getSourceType().name(), sourceId, label, t.getAmount(), t.getCoachAmount(), t.getGymAmount(),
                    t.getCurrency(), t.getReason(), t.getPaymentMethod(),
                    t.getSettlementStatus() == null ? null : t.getSettlementStatus().name(),
                    t.getPaymentId(), t.getPaymentReference(),
                    t.getClientProfileId(), clients.get(t.getClientProfileId()),
                    t.getCoachProfileId(), coaches.get(t.getCoachProfileId()),
                    t.getGymId(), gyms.get(t.getGymId()),
                    t.getInitiatedByUserId(), users.get(t.getInitiatedByUserId()),
                    t.getCreatedAt(), t.getCompletedAt());
        }).toList();
    }

    private static Map<Long, String> names(List<FinancialTransaction> list, Function<FinancialTransaction, Long> id,
                                           Function<Set<Long>, Map<Long, String>> load) {
        Set<Long> ids = list.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
        // A HashMap: Map.of() answers get(null) — a row with no coach — with an NPE.
        return ids.isEmpty() ? new HashMap<>() : new HashMap<>(load.apply(ids));
    }
}
