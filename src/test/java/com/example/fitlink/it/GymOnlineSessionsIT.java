package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.workinghours.repository.WorkingHoursRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Online sessions are the coach's own business (owner, 2026-10-03).
 *
 * <p>A gym runs its affiliated coaches' in-person timetable — working hours,
 * slots, packages — but may not create, change or remove anything online:
 * not a slot, not a working-hours row, not a package. Over HTTP, so the
 * ownership guard and the services are both in the path, as they are for the
 * app.
 */
class GymOnlineSessionsIT extends IntegrationTestBase {

    private static final String REFUSAL = "Online sessions are the coach's own";

    @Autowired private WorkingHoursRepository workingHoursRepository;

    private Long gymId;
    private Long coachId;
    private String gymToken;
    private String coachToken;

    @BeforeEach
    void affiliatedCoach() {
        gymId = fixtures.gym();
        coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        fixtures.priceSessions(coachId, new BigDecimal("400.00"));
        gymToken = fixtures.tokenForGymManager(gymId);
        coachToken = fixtures.tokenForCoach(coachId);
    }

    @Test
    @DisplayName("the gym cannot open an online slot for its coach; the coach still can")
    void gymCannotCreateAnOnlineSlot() {
        // Refused twice over: the role guard keeps a gym off this POST (403),
        // and the service refuses a gym an online slot behind it (409).
        HttpReply byGym = post(slots(), gymToken, null, slotJson("ONLINE"));
        assertThat(byGym.status()).isIn(403, 409);
        assertThat(onlineSlotCount()).isZero();

        HttpReply byCoach = post(slots(), coachToken, null, slotJson("ONLINE"));
        assertThat(byCoach.body()).doesNotContain(REFUSAL);
    }

    @Test
    @DisplayName("the gym can still change and remove the coach's in-person slots, but not online ones")
    void gymEditsInPersonSlotsOnly() {
        Long online = fixtures.slot(coachId, 2, DeliveryMode.ONLINE, LocalTime.of(18, 0));
        Long inPerson = fixtures.slot(coachId, 2, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));

        assertThat(patch(slots() + "/" + online, gymToken, "{\"maxClients\":3}").status())
                .as("an online slot is not the gym's to resize").isEqualTo(404);
        assertThat(delete(slots() + "/" + online, gymToken).status())
                .as("nor to remove").isEqualTo(404);

        assertThat(patch(slots() + "/" + inPerson, gymToken, "{\"maxClients\":3}").status()).isEqualTo(200);
        assertThat(patch(slots() + "/" + online, coachToken, "{\"maxClients\":3}").status())
                .as("the coach still manages their own").isEqualTo(200);
    }

    @Test
    @DisplayName("gym and coach each replace only their own half of the week")
    void eachSideSavesItsOwnHalf() {
        // The gym sets the floor time, the coach their evenings online.
        assertThat(put(hours(), gymToken, hoursJson(row("MONDAY", "09:00", "12:00", "IN_PERSON"))).status())
                .isEqualTo(200);
        assertThat(put(hours(), coachToken, hoursJson(row("TUESDAY", "18:00", "20:00", "ONLINE"))).status())
                .as("the coach's online save").isEqualTo(200);
        assertThat(storedWeek()).as("the coach's online save kept the gym's in-person week")
                .containsExactlyInAnyOrder("MONDAY/IN_PERSON", "TUESDAY/ONLINE");

        HttpReply gymWithOnline = put(hours(), gymToken, hoursJson(row("WEDNESDAY", "18:00", "20:00", "ONLINE")));
        assertThat(gymWithOnline.status()).isEqualTo(409);
        assertThat(gymWithOnline.body()).contains(REFUSAL);

        HttpReply coachWithInPerson = put(hours(), coachToken, hoursJson(row("FRIDAY", "09:00", "10:00", "IN_PERSON")));
        assertThat(coachWithInPerson.status()).as("an affiliated coach's floor time is the gym's").isEqualTo(409);

        assertThat(put(hours(), gymToken, hoursJson(row("THURSDAY", "10:00", "14:00", "IN_PERSON"))).status())
                .isEqualTo(200);
        assertThat(storedWeek()).as("the gym replaced its in-person week; the online week is untouched")
                .containsExactlyInAnyOrder("THURSDAY/IN_PERSON", "TUESDAY/ONLINE");
    }

    private List<String> storedWeek() {
        return inTransaction(() -> workingHoursRepository.findByCoachId(coachId).stream()
                .map(w -> w.getDayOfWeek().name() + "/" + w.getDeliveryMode()).toList());
    }

    @Test
    @DisplayName("the gym cannot place or retire the coach's online packages")
    void gymCannotTouchOnlinePackages() {
        HttpReply viaCoachRoute = post("/api/coaches/" + coachId + "/packages", gymToken, null,
                "{\"name\":\"Over video\",\"sessionCount\":4,\"price\":800,\"deliveryMode\":\"ONLINE\"}");
        assertThat(viaCoachRoute.status()).as("role guard (403) or service (409)").isIn(403, 409);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coach_packages WHERE coach_profile_id = ?", Long.class, coachId))
                .as("nothing was placed").isZero();

        Long online = fixtures.coachPackage(coachId, new BigDecimal("800.00"), PackageDelivery.ONLINE);
        Long inPerson = fixtures.coachPackage(coachId, new BigDecimal("900.00"), PackageDelivery.IN_PERSON);

        assertThat(patch("/api/packages/" + online + "/deactivate", gymToken, "{}").status())
                .as("the coach's online package is not the gym's to retire").isEqualTo(404);
        assertThat(patch("/api/packages/" + inPerson + "/deactivate", gymToken, "{}").status()).isEqualTo(200);
        assertThat(patch("/api/packages/" + online + "/deactivate", coachToken, "{}").status()).isEqualTo(200);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private long onlineSlotCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM availability_slots WHERE coach_profile_id = ? AND delivery_mode = 'ONLINE'",
                Long.class, coachId);
    }

    private String slots() { return "/api/coaches/" + coachId + "/availability"; }

    private String hours() { return "/api/coaches/" + coachId + "/working-hours"; }

    private static String slotJson(String mode) {
        LocalDate day = LocalDate.now().plusDays(3);
        return "{\"slotDate\":\"" + day + "\",\"startTime\":\"10:00\",\"endTime\":\"11:00\","
                + "\"maxClients\":1,\"deliveryMode\":\"" + mode + "\"}";
    }

    private static String row(String day, String start, String end, String mode) {
        return "{\"dayOfWeek\":\"" + day + "\",\"startTime\":\"" + start + "\",\"endTime\":\"" + end + "\","
                + "\"slotDurationMinutes\":60,\"maxClientsPerSlot\":1,\"deliveryMode\":\"" + mode + "\"}";
    }

    private static String hoursJson(String... rows) {
        return "{\"days\":[" + String.join(",", rows) + "]}";
    }

    private HttpReply put(String path, String token, String json) {
        try {
            var b = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json")
                    .PUT(java.net.http.HttpRequest.BodyPublishers.ofString(json));
            if (token != null) b.header("Authorization", "Bearer " + token);
            var r = java.net.http.HttpClient.newHttpClient()
                    .send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
