package com.example.fitlink.it;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.sessiontype.model.CoachSessionPricing;
import com.example.fitlink.sessiontype.model.GymSessionPricing;
import com.example.fitlink.sessiontype.model.SessionCategory;
import com.example.fitlink.sessiontype.model.SessionType;
import com.example.fitlink.sessiontype.repository.CoachSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.GymSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.SessionTypeRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * What a client's Explore card shows beyond the profile (2026-10-02): the
 * cheapest one-to-one price they can buy, whether there is an open slot later
 * today, and when the coach joined.
 */
class CoachDiscoveryFactsIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired SessionTypeRepository sessionTypes;
    @Autowired CoachSessionPricingRepository coachPrices;
    @Autowired GymSessionPricingRepository gymPrices;
    @Autowired CoachProfileRepository coaches;
    @Autowired GymRepository gyms;
    @Autowired AvailabilitySlotRepository slots;

    private Long client;
    private String clientToken;

    @BeforeEach
    void world() {
        client = fixtures.client();
        clientToken = fixtures.tokenForClient(client);
    }

    private SessionType onlineType() {
        return sessionTypes.findFirstByCategoryAndNameContainingIgnoreCase(SessionCategory.COACH, "online")
                .orElseGet(() -> sessionTypes.save(SessionType.builder()
                        .name("Online Session").category(SessionCategory.COACH).isActive(true).build()));
    }

    private SessionType inPersonType() {
        return sessionTypes.findFirstByCategoryAndNameContainingIgnoreCase(SessionCategory.COACH, "individual")
                .orElseThrow();
    }

    private void priceOnline(Long coachId, String price, boolean offersOnline) {
        inTransaction(() -> {
            var coach = coaches.findById(coachId).orElseThrow();
            coach.setOffersOnline(offersOnline);
            coaches.save(coach);
            coachPrices.save(CoachSessionPricing.builder()
                    .coach(coach).sessionType(onlineType()).priceEgp(new BigDecimal(price)).build());
        });
    }

    private void slotOn(Long coachId, LocalDate day, LocalTime at) {
        inTransaction(() -> {
            slots.save(AvailabilitySlot.builder()
                    .coach(coaches.findById(coachId).orElseThrow())
                    .slotDate(day).startTime(at).endTime(at.plusMinutes(30))
                    .maxClients(1).deliveryMode(DeliveryMode.IN_PERSON).build());
        });
    }

    private Map<Long, JsonNode> recommended() {
        HttpReply reply = httpGet("/api/coaches/recommended?clientProfileId=" + client, clientToken);
        assertThat(reply.status()).isEqualTo(200);
        try {
            Map<Long, JsonNode> byId = new HashMap<>();
            JSON.readTree(reply.body()).forEach(n -> byId.put(n.get("id").asLong(), n));
            return byId;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("starting price is the lower of the in-person and online prices the client can buy")
    void startingPrice() {
        Long cheaperOnline = fixtures.coach();          // in-person 500
        priceOnline(cheaperOnline, "300.00", true);
        Long onlineNotOffered = fixtures.coach();       // in-person 500; online priced but switched off
        priceOnline(onlineNotOffered, "200.00", false);
        Long gymPriced = fixtures.coach();
        Long gym = fixtures.gym();
        fixtures.affiliate(gymPriced, gym);
        inTransaction(() -> {
            coachPrices.deleteByCoachId(gymPriced);     // a gym coach sets no price of their own
            gymPrices.save(GymSessionPricing.builder()
                    .gym(gyms.findById(gym).orElseThrow()).sessionType(inPersonType())
                    .priceEgp(new BigDecimal("400.00")).build());
        });

        Map<Long, JsonNode> rows = recommended();
        assertThat(rows.get(cheaperOnline).get("startingPriceEgp").decimalValue()).isEqualByComparingTo("300");
        assertThat(rows.get(onlineNotOffered).get("startingPriceEgp").decimalValue()).isEqualByComparingTo("500");
        assertThat(rows.get(gymPriced).get("startingPriceEgp").decimalValue()).isEqualByComparingTo("400");
    }

    @Test
    @DisplayName("available today means an open slot still to start today, not just any upcoming one")
    void availableToday() {
        // A slot "later today" needs some of today left.
        assumeTrue(LocalTime.now().isBefore(LocalTime.of(22, 0)), "too close to midnight");
        Long today = fixtures.coach();
        slotOn(today, LocalDate.now(), LocalTime.of(22, 30));
        Long nextWeek = fixtures.coach();
        slotOn(nextWeek, LocalDate.now().plusDays(7), LocalTime.of(10, 0));
        Long none = fixtures.coach();

        Map<Long, JsonNode> rows = recommended();
        assertThat(rows.get(today).get("availableToday").asBoolean()).isTrue();
        assertThat(rows.get(nextWeek).get("availableToday").asBoolean()).isFalse();
        assertThat(rows.get(none).get("availableToday").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("every coach carries when they joined, for the New coaches order")
    void joinedAt() {
        Long coach = fixtures.coach();
        assertThat(recommended().get(coach).get("joinedAt")).isNotNull();
    }
}
