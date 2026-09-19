package com.example.fitlink.loyalty.service;

import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.loyalty.model.LoyaltyPerk;
import com.example.fitlink.loyalty.model.LoyaltyPerkScope;
import com.example.fitlink.loyalty.repository.LoyaltyPerkRepository;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.promo.dto.PromoDtos.ValidatePromoCodeRequest;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import com.example.fitlink.referral.service.ReferralService;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner rule, 2026-09-18 (round 2, decision B): no suspended client, coach or
 * gym gets any app perk — not points, not a perk redemption, not a promo
 * discount, not a referral bonus, and not new custom.
 *
 * <p>A suspended account cannot sign in at all (AuthSessionService refuses its
 * sessions), so everything the suspended person would do themselves is already
 * refused at the door. What is left, and what these tests cover, is what
 * <em>somebody else</em> does that would benefit them: a coach scanning a
 * suspended client's code, a new client signing up with a suspended client's
 * referral code, a client redeeming a suspended coach's perk or booking them.
 * The suspended-client redemptions are driven at the service layer because over
 * HTTP they never get past the 401.
 *
 * <p>Lives in this package because LoyaltyPerkServiceImpl is package-private;
 * see LoyaltyPerkRedemptionIT.
 */
class SuspendedPerksIT extends IntegrationTestBase {

    @Autowired private LoyaltyPerkServiceImpl loyaltyPerkService;
    @Autowired private LoyaltyPerkRepository loyaltyPerkRepository;
    @Autowired private QrCredentialService credentialService;
    @Autowired private QrRateLimiter rateLimiter;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PromoRedemptionService promoRedemptionService;
    @Autowired private ReferralService referralService;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private CoachProfileRepository coachProfileRepository;
    @Autowired private GymRepository gymRepository;

    @BeforeEach
    void clearLimiter() {
        rateLimiter.clear();
    }

    private Long userOfClient(Long clientId) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, clientId);
    }

    private Long userOfCoach(Long coachId) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coachId);
    }

    private Long managerOf(Long gymId) {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gymId);
    }

    private int suspend(Long userId) {
        return patch("/api/admin/users/" + userId + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"IT\",\"durationDays\":null}").status();
    }

    // ── loyalty points ───────────────────────────────────────────────────

    @Test
    @DisplayName("points: a suspended client's session code scanned by the coach earns them nothing")
    void suspendedClientEarnsNoPointsOnScan() {
        Long coach = fixtures.coach();
        var active = fixtures.paidSessionFor(coach, new BigDecimal("300.00"), SettlementStatus.HELD, LocalTime.of(9, 0));
        var suspended = fixtures.paidSessionFor(coach, new BigDecimal("300.00"), SettlementStatus.HELD, LocalTime.of(11, 0));
        String activeCode = code(active.bookingId());
        String suspendedCode = code(suspended.bookingId());
        assertThat(suspend(suspended.clientUserId())).isEqualTo(200);
        String scanner = fixtures.tokenForCoach(coach);

        post("/api/qr/verify", scanner, null, "{\"token\":\"" + activeCode + "\"}");
        post("/api/qr/verify", scanner, null, "{\"token\":\"" + suspendedCode + "\"}");

        assertThat(fixtures.loyaltyPoints(active.clientProfileId())).as("control: an active client earns").isPositive();
        assertThat(fixtures.loyaltyPoints(suspended.clientProfileId())).isZero();
    }

    private String code(Long bookingId) {
        return QrPayload.of(inTransaction(() -> credentialService.issueForBooking(
                bookingRepository.findById(bookingId).orElseThrow(), QrSettlementMode.RELEASE_HELD).rawToken()));
    }

    @Test
    @DisplayName("referral: signing up with a suspended client's code earns the referrer nothing")
    void suspendedReferrerEarnsNothing() {
        Long referrer = fixtures.client();
        jdbc.update("UPDATE client_profiles SET referral_code = 'SUSPREF' WHERE id = ?", referrer);
        assertThat(suspend(userOfClient(referrer))).isEqualTo(200);
        Long newcomer = fixtures.client();

        inTransaction(() -> referralService.applyReferralOnRegistration(
                clientProfileRepository.findById(newcomer).orElseThrow(), "SUSPREF"));

        assertThat(fixtures.loyaltyPoints(referrer)).isZero();
    }

    // ── perk redemption ──────────────────────────────────────────────────

    @Test
    @DisplayName("perks: a suspended client cannot spend points")
    void suspendedClientCannotRedeem() {
        Long client = fixtures.client();
        Long perk = fixtures.loyaltyPerk(100, null);
        fixtures.points(client, 100);
        assertThat(suspend(userOfClient(client))).isEqualTo(200);

        assertThatThrownBy(() -> inTransaction(() -> loyaltyPerkService.redeem(perk, client)))
                .isInstanceOf(ConflictException.class);
        assertThat(fixtures.loyaltyPoints(client)).isEqualTo(100);
    }

    @Test
    @DisplayName("perks: a perk from a suspended coach or gym cannot be redeemed, nor is it listed")
    void suspendedPartnerPerkIsRefused() {
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        Long coachPerk = inTransaction(() -> loyaltyPerkRepository.save(LoyaltyPerk.builder()
                .name("IT coach perk").pointCost(10).scope(LoyaltyPerkScope.COACH)
                .coach(coachProfileRepository.findById(coach).orElseThrow()).isActive(true).build()).getId());
        Long gymPerk = inTransaction(() -> loyaltyPerkRepository.save(LoyaltyPerk.builder()
                .name("IT gym perk").pointCost(10).scope(LoyaltyPerkScope.GYM)
                .gym(gymRepository.findById(gym).orElseThrow()).isActive(true).build()).getId());
        Long client = fixtures.client();
        fixtures.points(client, 100);
        assertThat(suspend(userOfCoach(coach))).isEqualTo(200);
        assertThat(suspend(managerOf(gym))).isEqualTo(200);

        String token = fixtures.tokenForClient(client);
        // Not found, like everything else about a suspended account (owner
        // rule 2026-09-19, interactions); was 409 from the service's own gate.
        assertThat(post("/api/loyalty-perks/" + coachPerk + "/redeem", token, null, "{}").status()).isEqualTo(404);
        assertThat(post("/api/loyalty-perks/" + gymPerk + "/redeem", token, null, "{}").status()).isEqualTo(404);
        assertThat(fixtures.loyaltyPoints(client)).isEqualTo(100);
        assertThat(inTransaction(() -> loyaltyPerkService.listActive()).stream()
                .map(p -> p.id()).toList()).doesNotContain(coachPerk, gymPerk);
    }

    // ── promo codes ──────────────────────────────────────────────────────

    @Test
    @DisplayName("promo: a suspended client cannot validate or redeem a code")
    void suspendedClientCannotUsePromo() {
        Long client = fixtures.client();
        String code = fixtures.promoCode(new BigDecimal("50.00"), false, null);
        assertThat(suspend(userOfClient(client))).isEqualTo(200);

        var result = inTransaction(() -> promoRedemptionService.validate(
                new ValidatePromoCodeRequest(code, null, null, new BigDecimal("300.00"), client)));
        assertThat(result.valid()).isFalse();
        assertThat(result.reason()).isEqualTo("CLIENT_SUSPENDED");
        assertThatThrownBy(() -> inTransaction(() -> promoRedemptionService.redeem(code, client,
                PromoContextType.BOOKING, 1L, null, null, new BigDecimal("300.00"))))
                .isInstanceOf(ConflictException.class);
        assertThat(fixtures.promoRedemptionCount(code)).isZero();
    }

    // ── new custom ───────────────────────────────────────────────────────

    @Test
    @DisplayName("custom: nobody can book a suspended coach, or buy from or register with a suspended gym")
    void suspendedProviderCannotBeSold() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 1);
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long tier = fixtures.membershipTier(gym, new BigDecimal("400.00"));
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        assertThat(suspend(userOfCoach(coach))).isEqualTo(200);
        assertThat(suspend(managerOf(gym))).isEqualTo(200);

        // 404 since the interactions rule (2026-09-19), which refuses these
        // before SuspensionGate's 409 is reached; the gate stays behind it.
        var booking = post("/api/bookings", token, null, "{\"clientProfileId\":" + client
                + ",\"availabilitySlotId\":" + slot + ",\"sessionType\":\"IN_PERSON\",\"paymentMethod\":\"VISA\"}");
        assertThat(booking.status()).as(booking.body()).isEqualTo(404);
        var place = post("/api/classes/" + classId + "/registrations", token, null,
                "{\"clientProfileId\":" + client + ",\"paymentMethod\":\"VISA\"}");
        assertThat(place.status()).as(place.body()).isEqualTo(404);
        var membership = post("/api/client-memberships/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}");
        assertThat(membership.status()).as(membership.body()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings WHERE client_profile_id = ?", Integer.class, client)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_registrations WHERE client_profile_id = ?", Integer.class, client)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM client_memberships WHERE client_profile_id = ?", Integer.class, client)).isZero();
    }
}
