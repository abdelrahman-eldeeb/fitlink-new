package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A booking carries its coach's photo and specialties, for the client's
 * "Next session" card (owner, 2026-10-03). The photo is the R2 file's URL only —
 * a coach with no uploaded file gets null, never an inline data URL.
 */
class BookingCoachFaceIT extends IntegrationTestBase {

    private static final AtomicInteger N = new AtomicInteger();

    @Autowired private BookingService bookingService;
    @Autowired private com.fasterxml.jackson.databind.ObjectMapper json;

    @Test
    @DisplayName("the client's booking list names the coach's photo URL and specialties, sorted")
    void bookingCarriesCoachPhotoAndSpecialties() {
        Long coachId = fixtures.coach();
        Long clientId = fixtures.client();
        int n = N.incrementAndGet();
        addSpecialty(coachId, "Zumba " + n);
        addSpecialty(coachId, "Boxing " + n);
        UUID photo = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO files (id, purpose, visibility, content_type, size_bytes, sha256,
                                          processing_status, created_at)
                VALUES (?, 'COACH_PHOTO', 'PUBLIC', 'image/jpeg', 10, ?, 'VALIDATED', now())""",
                photo, "0".repeat(64));
        jdbc.update("UPDATE coach_profiles SET photo_file_id = ? WHERE id = ?", photo, coachId);
        Long bookingId = book(coachId, clientId);

        JsonNode b = ownBooking(clientId, bookingId);
        assertThat(b.path("coachPhotoUrl").asText()).endsWith(photo + ".jpg");
        List<String> names = new ArrayList<>();
        b.path("coachSpecialtyNames").forEach(s -> names.add(s.asText()));
        assertThat(names).containsExactly("Boxing " + n, "Zumba " + n);
    }

    @Test
    @DisplayName("a coach with no uploaded photo gives null and an empty specialty list")
    void noPhotoIsNull() {
        Long coachId = fixtures.coach();
        Long clientId = fixtures.client();
        jdbc.update("UPDATE coach_profiles SET photo_file_id = NULL, photo_image = ? WHERE id = ?",
                "data:image/png;base64,AAAA", coachId);
        jdbc.update("DELETE FROM coach_specialties WHERE coach_profile_id = ?", coachId);
        Long bookingId = book(coachId, clientId);

        JsonNode b = ownBooking(clientId, bookingId);
        assertThat(b.hasNonNull("coachPhotoUrl")).isFalse();
        assertThat(b.path("coachSpecialtyNames").size()).isZero();
    }

    private void addSpecialty(Long coachId, String name) {
        Long id = jdbc.queryForObject("INSERT INTO specialties (name) VALUES (?) RETURNING id", Long.class, name);
        jdbc.update("INSERT INTO coach_specialties (coach_profile_id, specialty_id) VALUES (?, ?)", coachId, id);
    }

    private Long book(Long coachId, Long clientId) {
        Long slot = fixtures.slot(coachId, 1, DeliveryMode.IN_PERSON, LocalTime.of(10, 0));
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                clientId, slot, "IN_PERSON", null, null, null, null, false, false, "VISA"))).id();
    }

    private JsonNode ownBooking(Long clientId, Long bookingId) {
        HttpReply reply = get("/api/bookings/client/" + clientId, fixtures.tokenForClient(clientId));
        assertThat(reply.status()).isEqualTo(200);
        for (JsonNode b : parse(reply.body())) {
            if (b.path("id").asLong() == bookingId) return b;
        }
        throw new AssertionError("booking " + bookingId + " not in the client's list");
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException("Not JSON: " + body, e);
        }
    }

    private HttpReply get(String path, String token) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                            .uri(java.net.URI.create("http://localhost:" + port + path))
                            .header("Authorization", "Bearer " + token).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
