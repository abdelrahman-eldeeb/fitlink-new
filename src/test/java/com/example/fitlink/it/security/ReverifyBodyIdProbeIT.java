package com.example.fitlink.it.security;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RE-VERIFICATION PROBE (Agent 2, 2026-09-18): body-borne resource ids that
 * OwnershipGuard cannot see. Asserts the SECURE behaviour; failing = evidence.
 */
class ReverifyBodyIdProbeIT extends IntegrationTestBase {

    private static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"?([^\",}]+)").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    @Test
    @DisplayName("PROBE B1: a client cannot book a session on ANOTHER client's package (POST /api/bookings clientPackageId)")
    void cannotSpendSomeoneElsesPackage() {
        Long coach = fixtures.coach();
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("2000.00"));
        Long victim = fixtures.client();
        var bought = post("/api/client-packages/purchase", fixtures.tokenForClient(victim), null,
                "{\"clientProfileId\":" + victim + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"VISA\"}");
        String victimPackageId = field(bought.body(), "id");

        Long attacker = fixtures.client();
        Long slot = fixtures.slot(coach, 1);
        var booking = post("/api/bookings", fixtures.tokenForClient(attacker), null,
                "{\"clientProfileId\":" + attacker + ",\"availabilitySlotId\":" + slot
                        + ",\"sessionType\":\"IN_PERSON\",\"clientPackageId\":" + victimPackageId + "}");

        System.out.println("PROBE B1 victim purchase " + bought.status() + " (clientPackage " + victimPackageId + ")"
                + " | attacker books on it -> " + booking.status() + " " + booking.body()
                + " | attacker credit " + fixtures.clientBalance(attacker));
        assertThat(bought.status()).isIn(200, 201);
        assertThat(booking.status()).as("booking paid with a stranger's package").isNotIn(200, 201);
    }
}
