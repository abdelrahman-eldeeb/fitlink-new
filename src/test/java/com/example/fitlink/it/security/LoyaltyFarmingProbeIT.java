package com.example.fitlink.it.security;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SECURITY PROBE (audit 2026-09-18, Agent 2): loyalty-point farming through
 * repeated gym-entry scans. Asserts the SECURE behaviour (at most one gym
 * check-in reward per day); a failing test is evidence.
 *
 * <p>Disabled by owner decision 2026-09-18: every gym-entry scan keeps earning
 * its 10 points, uncapped (FL-20, accepted). Enable it if a daily cap is ever
 * adopted — it is the test for that rule.
 */
@Disabled("FL-20 accepted by the owner 2026-09-18: gym check-in points stay uncapped")
class LoyaltyFarmingProbeIT extends IntegrationTestBase {

    @Autowired private QrCredentialRepository credentialRepository;
    @Autowired private QrCredentialService credentialService;
    @Autowired private QrRateLimiter rateLimiter;

    private static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"?([^\",}]+)").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    @Test
    @DisplayName("PROBE: scanning one membership's entry pass many times in a day does not earn 10 points each time")
    void repeatedEntryScansDoNotFarmPoints() {
        rateLimiter.clear();
        Long gymId = fixtures.gym();
        Long tierId = fixtures.membershipTier(gymId, new BigDecimal("600.00"));
        Long client = fixtures.client();
        String clientToken = fixtures.tokenForClient(client);
        String gymToken = fixtures.tokenForGymManager(gymId);
        Long userId = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);

        var bought = post("/api/client-memberships/purchase", clientToken, null,
                "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tierId + ",\"paymentMethod\":\"VISA\"}");
        String membershipId = field(bought.body(), "id");

        StringBuilder trail = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            var pass = post("/api/users/" + userId + "/memberships/" + membershipId + "/entry-pass",
                    clientToken, null, "{}");
            String publicId = field(pass.body(), "publicId");
            String raw = inTransaction(() -> credentialService.rawTokenFor(
                    credentialRepository.findByPublicId(UUID.fromString(publicId)).orElseThrow()));
            var scan = post("/api/qr/verify", gymToken, null, "{\"token\":\"" + QrPayload.of(raw) + "\"}");
            trail.append(" #").append(i + 1).append(" pass ").append(pass.status())
                    .append(" scan ").append(scan.status()).append(" pts=").append(fixtures.loyaltyPoints(client));
        }
        int points = fixtures.loyaltyPoints(client);
        System.out.println("PROBE loyaltyFarm purchase " + bought.status() + " |" + trail + " | final points " + points);
        assertThat(bought.status()).isIn(200, 201);
        assertThat(points).as("25 purchase + 10 for ONE check-in today").isLessThanOrEqualTo(35);
    }
}
