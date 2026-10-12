package com.example.fitlink.it.support;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.SessionType;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.membership.model.MembershipTier;
import com.example.fitlink.membership.repository.MembershipTierRepository;
import com.example.fitlink.pkg.model.CoachPackage;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.pkg.repository.CoachPackageRepository;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentPurpose;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.platform.model.PlatformAccount;
import com.example.fitlink.platform.repository.PlatformAccountRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.auth.service.AuthSessionService;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.workinghours.model.DeliveryMode;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The smallest world each concurrency test needs, written straight through the
 * repositories.
 *
 * <p>Everything hands back ids rather than entities. The tests are not
 * transactional (see {@link IntegrationTestBase}), so an entity returned from
 * here would be detached with dead lazy proxies on it — and every path under
 * test walks a lazy association. Loading by id inside the racing transaction is
 * both what production does and the only thing that works.
 *
 * <p>The coach is independent, so the whole payment is theirs and the gym half
 * of every split is null. That keeps the assertions about where money went to
 * one balance instead of two; the split itself is already covered by the unit
 * tests, and it is not what these are checking.
 */
@RequiredArgsConstructor
public class Fixtures {

    /** Emails are unique per row and the schema enforces it on lower(email). */
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private final UserRepository userRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final PlatformAccountRepository platformAccountRepository;
    private final GymRepository gymRepository;
    private final CoachPackageRepository coachPackageRepository;
    private final MembershipTierRepository membershipTierRepository;
    private final com.example.fitlink.schedule.repository.ClassScheduleRepository classScheduleRepository;
    private final AuthSessionService authSessionService;
    private final com.example.fitlink.sessiontype.repository.SessionTypeRepository sessionTypeRepository;
    private final com.example.fitlink.sessiontype.repository.CoachSessionPricingRepository coachSessionPricingRepository;
    private final com.example.fitlink.promo.repository.PromoCodeRepository promoCodeRepository;
    private final com.example.fitlink.loyalty.repository.LoyaltyPerkRepository loyaltyPerkRepository;
    private final com.example.fitlink.token.service.TokenAccountService tokenAccountService;
    private final com.example.fitlink.token.service.TokenWalletService tokenWalletService;
    private final com.example.fitlink.token.service.TokenSettingsService tokenSettingsService;
    private final com.example.fitlink.promo.repository.PromoCodeRedemptionRepository promoCodeRedemptionRepository;

    /** Ids only — see the class javadoc for why. */
    public record Session(Long clientProfileId, Long clientUserId,
                          Long coachProfileId, Long coachUserId,
                          Long slotId, Long bookingId, Long paymentId) {}

    /** A client as sign-up makes one: closed to coach inquiries (phase_au). */
    @Transactional
    public Long client() {
        return client(true);
    }

    /**
     * A client who chose to be open to coach inquiries — the only kind that
     * appears in the coach directory, and whose profile, health notes and
     * progress an approved coach may read before working with them. Explicit,
     * so a test about prospects cannot pass or fail on what the default is.
     */
    @Transactional
    public Long openClient() {
        return client(false);
    }

    private Long client(boolean blockCoachInquiries) {
        User user = userRepository.save(user(UserRole.CLIENT, "client"));
        return clientProfileRepository.save(ClientProfile.builder()
                .user(user)
                .creditBalance(BigDecimal.ZERO)
                .blockCoachInquiries(blockCoachInquiries)
                .build()).getId();
    }

    /** The price every fixture coach charges unless a test overrides it. */
    public static final BigDecimal DEFAULT_SESSION_PRICE = new BigDecimal("500.00");

    /**
     * An approved independent coach, priced.
     *
     * <p>The pricing row is not optional decoration. A booking's price is
     * resolved server-side from the coach and the slot's delivery mode, and a
     * coach with no price for that mode is deliberately unbookable — so an
     * unpriced fixture coach would fail every booking test with "this coach
     * hasn't set a price", which is exactly what happened when the resolver
     * landed. Production cannot reach that state either: slot creation refuses
     * to publish a slot in a mode the coach has not priced.
     */
    @Transactional
    public Long coach() {
        User user = userRepository.save(user(UserRole.COACH, "coach"));
        Long coachProfileId = coachProfileRepository.save(CoachProfile.builder()
                .user(user)
                .isIndependent(true)
                .approvalStatus(ApprovalStatus.APPROVED)
                .creditBalance(BigDecimal.ZERO)
                .build()).getId();
        priceSessions(coachProfileId, DEFAULT_SESSION_PRICE);
        return coachProfileId;
    }

    /** An approved gym with a manager account of its own. */
    @Transactional
    public Long gym() {
        return gym(ApprovalStatus.APPROVED);
    }

    /** A gym still awaiting admin approval — the kind no public list may show. */
    @Transactional
    public Long pendingGym() {
        return gym(ApprovalStatus.PENDING);
    }

    private Long gym(ApprovalStatus status) {
        User manager = userRepository.save(user(UserRole.GYM_MANAGER, "gym"));
        long n = SEQUENCE.get();
        return gymRepository.save(Gym.builder()
                .manager(manager)
                .businessName("IT Gym " + n)
                .registrationNumber("IT-REG-" + n)
                .address("1 Test Street")
                .city("Alexandria")
                .approvalStatus(status)
                .creditBalance(BigDecimal.ZERO)
                .build()).getId();
    }

    /** Puts a coach on a gym's books, on a 30% revenue share. */
    @Transactional
    public void affiliate(Long coachProfileId, Long gymId) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId).orElseThrow();
        coach.setAffiliatedGym(gymRepository.findById(gymId).orElseThrow());
        coach.setIsIndependent(false);
        coach.setGymRevenueSharePercentage(new BigDecimal("30.00"));
        coachProfileRepository.save(coach);
    }

    /** A time-based in-person package, so "still usable" turns only on its expiry. */
    @Transactional
    public Long coachPackage(Long coachProfileId, BigDecimal price) {
        return coachPackage(coachProfileId, price, PackageDelivery.IN_PERSON);
    }

    @Transactional
    public Long coachPackage(Long coachProfileId, BigDecimal price, PackageDelivery delivery) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId).orElseThrow();
        return coachPackageRepository.save(CoachPackage.builder()
                .coach(coach)
                .name("IT Package " + SEQUENCE.incrementAndGet())
                .packageType(PackageType.TIME_BASED)
                // Outlives the fixture slots (day 30): a package can't pay for a
                // session on its expiry date or later (owner rule 2026-10-12).
                .durationDays(60)
                .price(price)
                .deliveryMode(delivery)
                .isActive(true)
                .build()).getId();
    }

    /** A class a month out at a fixture gym, nobody registered, no coach yet. */
    @Transactional
    public Long classSchedule(Long gymId, int totalSlots) {
        return classScheduleRepository.save(com.example.fitlink.schedule.model.ClassSchedule.builder()
                .gym(gymRepository.findById(gymId).orElseThrow())
                .className("IT Class " + SEQUENCE.incrementAndGet())
                .classDate(LocalDate.now().plusDays(30))
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(11, 0))
                .totalSlots(totalSlots)
                .availableSlots(totalSlots)
                .priceEgp(new BigDecimal("100.00"))
                .build()).getId();
    }

    @Transactional
    public Long membershipTier(Long gymId, BigDecimal price) {
        return membershipTierRepository.save(MembershipTier.builder()
                .gym(gymRepository.findById(gymId).orElseThrow())
                .name("IT Tier " + SEQUENCE.incrementAndGet())
                .price(price)
                .durationDays(30)
                .isActive(true)
                .build()).getId();
    }

    /**
     * A free slot, far enough out that no notice rule and no reminder job has
     * any opinion about it.
     */
    @Transactional
    public Long slot(Long coachProfileId, int maxClients) {
        return slot(coachProfileId, maxClients, DeliveryMode.IN_PERSON, LocalTime.of(10, 0));
    }

    /** A slot in a named format, at a named hour — two slots on one day need
     *  different times or the coach's own schedule refuses the second. */
    @Transactional
    public Long slot(Long coachProfileId, int maxClients, DeliveryMode mode, LocalTime startsAt) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId).orElseThrow();
        return availabilitySlotRepository.save(AvailabilitySlot.builder()
                .coach(coach)
                .slotDate(LocalDate.now().plusDays(30))
                .startTime(startsAt)
                .endTime(startsAt.plusHours(1))
                .maxClients(maxClients)
                .deliveryMode(mode)
                .build()).getId();
    }

    /**
     * A confirmed session and the card payment behind it, in whichever
     * settlement state the test needs.
     *
     * <p>{@code HELD} also credits the platform's holding account with the
     * amount, because that is where a card payment sits until the scan —
     * asserting that escrow ends at zero is only meaningful if it started at
     * the amount. {@code RELEASED} credits the coach instead, which is where a
     * released payment already is by the time anyone refunds it.
     */
    @Transactional
    public Session paidSession(BigDecimal amount, SettlementStatus settlement) {
        return paidSessionFor(coach(), amount, settlement, LocalTime.of(10, 0));
    }

    /**
     * The same, against a coach the caller already has — the only way to build
     * two payments that land in ONE balance, which is what a lost update on that
     * balance needs. {@link #paidSession} mints a fresh coach every time and so
     * can never produce the case.
     */
    @Transactional
    public Session paidSessionFor(Long coachProfileId, BigDecimal amount,
                                  SettlementStatus settlement, LocalTime startsAt) {
        Long clientProfileId = client();
        Long slotId = slot(coachProfileId, 1, DeliveryMode.IN_PERSON, startsAt);

        ClientProfile client = clientProfileRepository.findById(clientProfileId).orElseThrow();
        CoachProfile coach = coachProfileRepository.findById(coachProfileId).orElseThrow();
        AvailabilitySlot slot = availabilitySlotRepository.findById(slotId).orElseThrow();

        Booking booking = bookingRepository.save(Booking.builder()
                .client(client)
                .coach(coach)
                .availabilitySlot(slot)
                .sessionType(SessionType.INDIVIDUAL)
                .status(BookingStatus.CONFIRMED)
                .scheduledStart(LocalDateTime.of(slot.getSlotDate(), slot.getStartTime()))
                .scheduledEnd(LocalDateTime.of(slot.getSlotDate(), slot.getEndTime()))
                .price(amount)
                .build());

        Payment payment = paymentRepository.save(Payment.builder()
                .booking(booking)
                .client(client)
                .amount(amount)
                // Independent coach: the whole payment is theirs, no gym side.
                .coachPayoutAmount(amount)
                .gymPayoutAmount(null)
                .purpose(PaymentPurpose.BOOKING)
                .status(PaymentStatus.COMPLETED)
                .paidAt(LocalDateTime.now())
                .settlementStatus(settlement)
                .releasedAt(settlement == SettlementStatus.RELEASED ? LocalDateTime.now() : null)
                .build());

        if (settlement == SettlementStatus.HELD) {
            creditPlatform(amount);
        } else {
            coach.setCreditBalance(coach.getCreditBalance().add(amount));
            coachProfileRepository.save(coach);
        }

        return new Session(clientProfileId, client.getUser().getId(),
                coachProfileId, coach.getUser().getId(),
                slotId, booking.getId(), payment.getId());
    }

    /**
     * A bearer token for this profile's user, issued the way a login issues one.
     *
     * <p>Minted through {@code AuthSessionService} rather than by posting to
     * {@code /api/auth/login/password}, so a test that is about something else
     * does not also depend on registration validation, password rules and the
     * certification-document policy all still passing.
     */
    @Transactional
    public String tokenForClient(Long clientProfileId) {
        User user = clientProfileRepository.findById(clientProfileId).orElseThrow().getUser();
        return authSessionService.issue(user, "integration-test", "127.0.0.1").token();
    }

    /** The same, for a fixture coach. */
    @Transactional
    public String tokenForCoach(Long coachProfileId) {
        User user = coachProfileRepository.findById(coachProfileId).orElseThrow().getUser();
        return authSessionService.issue(user, "integration-test", "127.0.0.1").token();
    }

    /** The same, for the manager of a fixture gym. */
    @Transactional
    public String tokenForGymManager(Long gymId) {
        User manager = gymRepository.findById(gymId).orElseThrow().getManager();
        return authSessionService.issue(manager, "integration-test", "127.0.0.1").token();
    }

    /** Grants FitLink Tokens the way admin does (phase_bu): a lot at today's
     *  Token value, a ledger row, a reason and an admin. */
    @Transactional
    public void tokens(Long clientProfileId, int units) {
        User admin = userRepository.save(user(UserRole.ADMIN, "admin"));
        tokenAccountService.adjust(clientProfileId, units, "integration-test grant", admin.getId());
    }

    public int tokenBalance(Long clientProfileId) {
        return tokenWalletService.balance(clientProfileId);
    }

    /** Sets the value new Tokens are locked at. */
    @Transactional
    public void tokenValue(BigDecimal egp) {
        User admin = userRepository.save(user(UserRole.ADMIN, "admin"));
        tokenSettingsService.updateValue(egp, admin.getId());
    }

    /** A fresh administrator account, signed in. */
    @Transactional
    public String adminToken() {
        User admin = userRepository.save(user(UserRole.ADMIN, "admin"));
        return authSessionService.issue(admin, "integration-test", "127.0.0.1").token();
    }

    /**
     * What the coach charges for a one-to-one session, as the server sees it.
     *
     * <p>Needed because the price of a booking is no longer whatever the request
     * body claimed — BookingServiceImpl resolves it through
     * SessionPricingResolver, which looks for a COACH-category SessionType whose
     * name contains "individual" and then that coach's row against it. A slot
     * with no such price is unbookable by design, so any test that books has to
     * set one.
     *
     * <p>NOTE the two SessionTypes: this is
     * {@code sessiontype.model.SessionType} (a priced catalogue row), not the
     * {@code booking.model.SessionType} enum already imported above. They are
     * different types with the same simple name, which is why this one is
     * spelled out in full.
     */
    @Transactional
    public void priceSessions(Long coachProfileId, BigDecimal price) {
        com.example.fitlink.sessiontype.model.SessionType type = sessionTypeRepository
                .findFirstByCategoryAndNameContainingIgnoreCase(
                        com.example.fitlink.sessiontype.model.SessionCategory.COACH, "individual")
                .orElseGet(() -> sessionTypeRepository.save(
                        com.example.fitlink.sessiontype.model.SessionType.builder()
                                .name("Individual Session")
                                .category(com.example.fitlink.sessiontype.model.SessionCategory.COACH)
                                .isActive(true)
                                .build()));
        coachSessionPricingRepository.save(
                com.example.fitlink.sessiontype.model.CoachSessionPricing.builder()
                        .coach(coachProfileRepository.findById(coachProfileId).orElseThrow())
                        .sessionType(type)
                        .priceEgp(price)
                        .build());
    }

    /** A platform-wide perk, priced in points. */
    @Transactional
    public Long loyaltyPerk(int pointCost, Integer redemptionLimit) {
        return loyaltyPerkRepository.save(com.example.fitlink.loyalty.model.LoyaltyPerk.builder()
                .name("IT Perk " + SEQUENCE.incrementAndGet())
                .pointCost(pointCost)
                .redemptionLimit(redemptionLimit)
                .scope(com.example.fitlink.loyalty.model.LoyaltyPerkScope.PLATFORM)
                .isActive(true)
                .build()).getId();
    }

    @Transactional
    public void points(Long clientProfileId, int points) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId).orElseThrow();
        client.setLoyaltyPoints(points);
        clientProfileRepository.save(client);
    }

    @Transactional(readOnly = true)
    public int loyaltyPoints(Long clientProfileId) {
        return clientProfileRepository.findById(clientProfileId).orElseThrow().getLoyaltyPoints();
    }

    /** Puts spendable credit on a client's ledger. */
    @Transactional
    public void credit(Long clientProfileId, BigDecimal amount) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId).orElseThrow();
        client.setCreditBalance(amount);
        clientProfileRepository.save(client);
    }

    public BigDecimal clientBalance(Long clientProfileId) {
        return clientProfileRepository.findById(clientProfileId).orElseThrow().getCreditBalance();
    }

    /** A platform-wide code, single-use unless the test says otherwise. */
    @Transactional
    public String promoCode(BigDecimal fixedDiscount, boolean singleUse, Integer maxPerClient) {
        String code = "IT-PROMO-" + SEQUENCE.incrementAndGet();
        promoCodeRepository.save(com.example.fitlink.promo.model.PromoCode.builder()
                .code(code)
                .discountType(com.example.fitlink.promo.model.DiscountType.FIXED_AMOUNT)
                .discountValue(fixedDiscount)
                .scope(com.example.fitlink.promo.model.PromoScope.PLATFORM)
                .singleUse(singleUse)
                .maxPerClient(maxPerClient)
                .isActive(true)
                .build());
        return code;
    }

    @Transactional(readOnly = true)
    public long promoRedemptionCount(String code) {
        return promoCodeRepository.findByCodeIgnoreCase(code)
                .map(pc -> promoCodeRedemptionRepository.countByPromoCodeId(pc.getId()))
                .orElse(0L);
    }

    // ── reading balances back ────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public BigDecimal coachBalance(Long coachProfileId) {
        return coachProfileRepository.findById(coachProfileId).orElseThrow().getCreditBalance();
    }

    @Transactional(readOnly = true)
    public BigDecimal platformBalance() {
        return platformAccountRepository.findSingleton().orElseThrow().getCreditBalance();
    }

    private void creditPlatform(BigDecimal amount) {
        PlatformAccount account = platformAccountRepository.findSingleton().orElseThrow();
        account.setCreditBalance(account.getCreditBalance().add(amount));
        account.setUpdatedAt(LocalDateTime.now());
        platformAccountRepository.save(account);
    }

    private User user(UserRole role, String label) {
        long n = SEQUENCE.incrementAndGet();
        return User.builder()
                .email("it-" + label + "-" + n + "@example.test")
                .fullName("IT " + label + " " + n)
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
    }
}
