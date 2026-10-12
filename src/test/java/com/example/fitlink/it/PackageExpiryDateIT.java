package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner rule 2026-10-12: package credit cannot pay for a session on the day the
 * package expires, or later. Expiry is stored as midnight opening the expiry
 * date, so the last usable day is the one before — and the check is against the
 * session's date, not just "is the package still alive right now", which let a
 * client book a session for the expiry date while the package was still live.
 */
class PackageExpiryDateIT extends IntegrationTestBase {

    private static final String REFUSAL = "can't be used for a session on that day or later";

    private Long client;
    private String token;
    private Long coach;
    private Long clientPackage;
    private final LocalDate expiryDate = LocalDate.now().plusDays(10);

    @BeforeEach
    void buyPackage() {
        client = fixtures.client();
        token = fixtures.tokenForClient(client);
        coach = fixtures.coach();
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("900.00"));
        assertThat(post("/api/client-packages/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg
                        + ",\"paymentMethod\":\"VISA\"}").status()).isEqualTo(201);
        clientPackage = jdbc.queryForObject(
                "SELECT id FROM client_packages WHERE client_profile_id = ?", Long.class, client);
        expireAt(expiryDate.atStartOfDay());
    }

    @Test
    @DisplayName("a session on the expiry date is refused, and nothing is booked")
    void expiryDateRefused() {
        var reply = bookWithPackage(slotOn(expiryDate, 9));
        assertThat(reply.status()).as(reply.body()).isEqualTo(409);
        assertThat(reply.body()).contains(REFUSAL);
        assertThat(packageBookings()).isZero();
    }

    @Test
    @DisplayName("the day before the expiry date is the last day the package pays for")
    void dayBeforeAllowed() {
        var reply = bookWithPackage(slotOn(expiryDate.minusDays(1), 20));
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        assertThat(packageBookings()).isEqualTo(1);
    }

    @Test
    @DisplayName("any later date is refused too")
    void afterExpiryRefused() {
        var reply = bookWithPackage(slotOn(expiryDate.plusDays(2), 9));
        assertThat(reply.status()).as(reply.body()).isEqualTo(409);
        assertThat(reply.body()).contains(REFUSAL);
    }

    @Test
    @DisplayName("an expiry later in the day still closes that whole date")
    void midDayExpiryClosesTheDate() {
        expireAt(expiryDate.atTime(18, 0));
        var reply = bookWithPackage(slotOn(expiryDate, 9));
        assertThat(reply.status()).as(reply.body()).isEqualTo(409);
        assertThat(reply.body()).contains(REFUSAL);
    }

    @Test
    @DisplayName("a package with no expiry pays for any date")
    void noExpiryNoDateLimit() {
        expireAt(null);
        var reply = bookWithPackage(slotOn(LocalDate.now().plusDays(60), 9));
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
    }

    @Test
    @DisplayName("a package session cannot be rescheduled onto the expiry date, but can move earlier")
    void rescheduleFollowsTheSameRule() {
        var booked = bookWithPackage(slotOn(expiryDate.minusDays(1), 9));
        assertThat(booked.status()).as(booked.body()).isEqualTo(201);
        Long bookingId = jdbc.queryForObject(
                "SELECT id FROM bookings WHERE client_package_id = ?", Long.class, clientPackage);
        String coachToken = fixtures.tokenForCoach(coach);

        var onto = post("/api/bookings/" + bookingId + "/reschedule-requests", coachToken, null,
                "{\"proposedSlotId\":" + slotOn(expiryDate, 11) + "}");
        assertThat(onto.status()).as(onto.body()).isEqualTo(409);
        assertThat(onto.body()).contains(REFUSAL);

        var earlier = post("/api/bookings/" + bookingId + "/reschedule-requests", token, null,
                "{\"proposedSlotId\":" + slotOn(expiryDate.minusDays(3), 11) + "}");
        assertThat(earlier.status()).as(earlier.body()).isEqualTo(201);
    }

    private void expireAt(LocalDateTime at) {
        jdbc.update("UPDATE client_packages SET expires_at = ? WHERE id = ?", at, clientPackage);
    }

    private Long slotOn(LocalDate date, int hour) {
        Long slot = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(hour, 0));
        jdbc.update("UPDATE availability_slots SET slot_date = ? WHERE id = ?", date, slot);
        return slot;
    }

    private HttpReply bookWithPackage(Long slotId) {
        return post("/api/bookings", token, null,
                "{\"clientProfileId\":" + client + ",\"availabilitySlotId\":" + slotId
                        + ",\"sessionType\":\"INDIVIDUAL\",\"clientPackageId\":" + clientPackage + "}");
    }

    private int packageBookings() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM bookings WHERE client_package_id = ?",
                Integer.class, clientPackage);
    }
}
