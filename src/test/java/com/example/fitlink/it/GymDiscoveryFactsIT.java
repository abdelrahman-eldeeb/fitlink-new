package com.example.fitlink.it;

import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.membership.model.MembershipTier;
import com.example.fitlink.membership.repository.MembershipTierRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a client's Explore gym card shows beyond the profile (2026-10-02): the
 * cheapest gym-wide membership as a monthly price, and search by area.
 */
class GymDiscoveryFactsIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MembershipTierRepository tiers;
    @Autowired GymRepository gyms;
    @Autowired CoachProfileRepository coaches;

    private String clientToken;

    @BeforeEach
    void world() {
        clientToken = fixtures.tokenForClient(fixtures.client());
    }

    private void tier(Long gymId, String price, int days, boolean active, Long coachId) {
        inTransaction(() -> {
            tiers.save(MembershipTier.builder()
                    .gym(gyms.findById(gymId).orElseThrow())
                    .coachProfile(coachId == null ? null : coaches.findById(coachId).orElseThrow())
                    .name("Tier " + price).price(new BigDecimal(price)).durationDays(days)
                    .isActive(active).build());
        });
    }

    private Map<Long, JsonNode> search(String query) {
        HttpReply reply = httpGet("/api/gyms/search" + query, clientToken);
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
    @DisplayName("starting price is the cheapest active gym-wide tier, per month, rounded up")
    void monthlyPrice() {
        Long gym = fixtures.gym();
        tier(gym, "2100.00", 90, true, null);   // 700 / month — the cheapest
        tier(gym, "900.00", 30, true, null);    // 900 / month
        tier(gym, "100.00", 30, false, null);   // inactive: ignored
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        tier(gym, "50.00", 30, true, coach);    // buys one coach, not the gym: ignored
        Long rounding = fixtures.gym();
        tier(rounding, "1000.00", 365, true, null); // 82.19… → 83
        Long none = fixtures.gym();

        Map<Long, JsonNode> rows = search("");
        assertThat(rows.get(gym).get("startingMonthlyPriceEgp").decimalValue()).isEqualByComparingTo("700");
        assertThat(rows.get(rounding).get("startingMonthlyPriceEgp").decimalValue()).isEqualByComparingTo("83");
        // The API drops nulls.
        assertThat(rows.get(none).get("startingMonthlyPriceEgp")).isNull();
    }

    @Test
    @DisplayName("the search box finds a gym by its area, not only its name")
    void searchByArea() {
        Long gym = fixtures.gym();
        inTransaction(() -> {
            var g = gyms.findById(gym).orElseThrow();
            g.setArea("Zzqarea Heights");
            gyms.save(g);
        });
        assertThat(search("?search=zzqarea").keySet()).containsExactly(gym);
    }
}
