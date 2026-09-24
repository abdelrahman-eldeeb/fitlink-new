package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.dto.BookingDtos.CreateExternalBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * External bookings (phase_bq), over HTTP, against Postgres: a coach or gym
 * books someone who arranged it directly, by name and phone. The booking takes
 * exactly one place from the same count FitLink bookings take from — so a
 * FitLink client sees the slot or class fill — and nothing else: no account,
 * payment, QR code, package, membership, credit, points or message. Its coach
 * or gym cancels it at any time and the place comes back.
 */
class ExternalBookingIT extends IntegrationTestBase {

    private static final String PHONE = "01012345678";

    @Autowired private BookingService bookingService;
    @Autowired private ClassRegistrationService registrationService;
    @Autowired private ObjectMapper json;

    private Long coachId;
    private Long gymId;

    @BeforeEach
    void aCoachAndAGym() {
        coachId = fixtures.coach();
        gymId = fixtures.gym();
    }

    // ── coach session slots ──────────────────────────────────────────────────

    @Test
    @DisplayName("1 — capacity 5, two FitLink bookings: an external booking makes it 3 taken, 2 free")
    void externalTakesOneSeat() {
        Long slot = fixtures.slot(coachId, 5);
        bookFitLink(slot, 2);

        HttpReply reply = addExternal(coachId, slot, "John Smith", PHONE, fixtures.tokenForCoach(coachId));
        assertThat(reply.status()).isEqualTo(201);
        JsonNode booking = parse(reply.body());
        assertThat(booking.path("bookingSource").asText()).isEqualTo("EXTERNAL");
        assertThat(booking.path("clientType").asText()).isEqualTo("EXTERNAL");
        assertThat(booking.path("paymentConfirmationStatus").asText()).isEqualTo("NOT_APPLICABLE");
        assertThat(booking.path("clientProfileId").isNull() || booking.path("clientProfileId").isMissingNode()).isTrue();
        assertThat(booking.path("clientFullName").asText()).isEqualTo("John Smith");
        assertThat(booking.path("clientPhoneNumber").asText()).isEqualTo(PHONE);

        JsonNode s = slotAsClientSeesIt(slot);
        assertThat(s.path("maxClients").asInt()).isEqualTo(5);
        assertThat(s.path("bookedCount").asInt()).isEqualTo(3);
        assertThat(s.path("isBooked").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("3 — a full slot refuses an external booking and creates nothing")
    void fullSlotRefused() {
        Long slot = fixtures.slot(coachId, 5);
        bookFitLink(slot, 5);

        HttpReply reply = addExternal(coachId, slot, "John Smith", PHONE, fixtures.tokenForCoach(coachId));
        assertThat(reply.status()).isEqualTo(409);
        assertThat(externalsOnSlot(slot)).isZero();
        assertThat(liveOnSlot(slot)).isEqualTo(5);
    }

    @Test
    @DisplayName("5/14 — 3 FitLink + 2 external fill 5: the slot shows full and a FitLink client can't book it")
    void mixedOccupancyFillsTheSlot() {
        Long slot = fixtures.slot(coachId, 5);
        bookFitLink(slot, 3);
        String coach = fixtures.tokenForCoach(coachId);
        assertThat(addExternal(coachId, slot, "A External", PHONE, coach).status()).isEqualTo(201);
        assertThat(addExternal(coachId, slot, "B External", "01112345678", coach).status()).isEqualTo(201);

        JsonNode s = slotAsClientSeesIt(slot);
        assertThat(s.path("bookedCount").asInt()).isEqualTo(5);
        assertThat(s.path("isBooked").asBoolean()).isTrue();
        // The open-slot list a client books from leaves it out.
        assertThat(slotIds(get("/api/coaches/" + coachId + "/availability",
                fixtures.tokenForClient(fixtures.client())))).doesNotContain(slot);

        Long late = fixtures.client();
        HttpReply refused = post("/api/bookings", fixtures.tokenForClient(late), null,
                "{\"clientProfileId\":" + late + ",\"availabilitySlotId\":" + slot
                        + ",\"sessionType\":\"IN_PERSON\",\"paymentMethod\":\"VISA\"}");
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body()).contains("full");
        assertThat(liveOnSlot(slot)).isEqualTo(5);
    }

    @Test
    @DisplayName("6 — the coach cancels an external booking in a full slot: 4 taken, 1 free, booking CANCELLED")
    void cancelReleasesTheSeat() {
        Long slot = fixtures.slot(coachId, 5);
        bookFitLink(slot, 4);
        Long external = id(addExternal(coachId, slot, "John Smith", PHONE, fixtures.tokenForCoach(coachId)));
        assertThat(slotAsClientSeesIt(slot).path("isBooked").asBoolean()).isTrue();

        HttpReply cancel = patch("/api/bookings/" + external + "/coach-cancel", fixtures.tokenForCoach(coachId), null);
        assertThat(cancel.status()).isEqualTo(200);
        assertThat(status(external)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT cancelled_by FROM bookings WHERE id = ?", String.class, external))
                .isEqualTo("COACH");
        JsonNode s = slotAsClientSeesIt(slot);
        assertThat(s.path("bookedCount").asInt()).isEqualTo(4);
        assertThat(s.path("isBooked").asBoolean()).isFalse();

        // No fee, no strike: none of the coach-cancellation consequences.
        assertThat(jdbc.queryForObject("SELECT cancellation_strikes FROM coach_profiles WHERE id = ?",
                Integer.class, coachId)).isZero();
        assertThat(count("SELECT COUNT(*) FROM penalty_charges WHERE booking_id = ?", external)).isZero();
        // A second press changes nothing.
        assertThat(patch("/api/bookings/" + external + "/coach-cancel", fixtures.tokenForCoach(coachId), null)
                .status()).isEqualTo(200);
    }

    @Test
    @DisplayName("7 — cancelling ten minutes before the start, and after it started, both go through")
    void cancelAnyTime() {
        String coach = fixtures.tokenForCoach(coachId);
        Long soon = id(addExternal(coachId, fixtures.slot(coachId, 3), "Soon", PHONE, coach));
        startsIn(soon, 10);
        assertThat(patch("/api/bookings/" + soon + "/coach-cancel", coach, null).status()).isEqualTo(200);
        assertThat(status(soon)).isEqualTo("CANCELLED");

        Long started = id(addExternal(coachId, fixtures.slot(coachId, 3, DeliveryMode.IN_PERSON, LocalTime.of(12, 0)),
                "Started", PHONE, coach));
        startsIn(started, -20);
        assertThat(patch("/api/bookings/" + started + "/coach-cancel", coach, null).status()).isEqualTo(200);
        assertThat(status(started)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("9/10/11 — name and phone only: no FitLink user, payment, QR, credit, points or message")
    void paymentAndEntitlementIsolation() {
        Long slot = fixtures.slot(coachId, 2);
        long users = count("SELECT COUNT(*) FROM users");
        long clients = count("SELECT COUNT(*) FROM client_profiles");
        long payments = count("SELECT COUNT(*) FROM payments");
        long credentials = count("SELECT COUNT(*) FROM qr_credentials");
        long notifications = count("SELECT COUNT(*) FROM notifications");
        long promoUses = count("SELECT COUNT(*) FROM promo_code_redemptions");
        long penalties = count("SELECT COUNT(*) FROM penalty_charges");
        BigDecimal platform = fixtures.platformBalance();
        BigDecimal coachBalance = fixtures.coachBalance(coachId);

        // The whole body: no email, no account, no payment method, no package.
        Long external = id(post("/api/coaches/" + coachId + "/external-bookings", fixtures.tokenForCoach(coachId), null,
                "{\"availabilitySlotId\":" + slot + ",\"clientName\":\"John Smith\",\"clientPhone\":\"" + PHONE + "\"}"));

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM bookings WHERE id = ?", external);
        assertThat(row.get("booking_source")).isEqualTo("EXTERNAL");
        assertThat(row.get("client_profile_id")).isNull();
        assertThat(row.get("payment_confirmation_status")).isEqualTo("NOT_APPLICABLE");
        assertThat(row.get("payment_method")).isNull();
        assertThat(row.get("client_package_id")).isNull();
        assertThat(row.get("client_membership_id")).isNull();
        assertThat((BigDecimal) row.get("price")).isEqualByComparingTo("0");

        assertThat(count("SELECT COUNT(*) FROM users")).isEqualTo(users);
        assertThat(count("SELECT COUNT(*) FROM client_profiles")).isEqualTo(clients);
        assertThat(count("SELECT COUNT(*) FROM payments")).isEqualTo(payments);
        assertThat(count("SELECT COUNT(*) FROM qr_credentials")).isEqualTo(credentials);
        assertThat(count("SELECT COUNT(*) FROM notifications")).isEqualTo(notifications);
        assertThat(count("SELECT COUNT(*) FROM promo_code_redemptions")).isEqualTo(promoUses);
        assertThat(count("SELECT COUNT(*) FROM penalty_charges")).isEqualTo(penalties);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(platform);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(coachBalance);

        // Cancelling moves nothing either.
        patch("/api/bookings/" + external + "/coach-cancel", fixtures.tokenForCoach(coachId), null);
        assertThat(count("SELECT COUNT(*) FROM payments")).isEqualTo(payments);
        assertThat(count("SELECT COUNT(*) FROM notifications")).isEqualTo(notifications);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(platform);
    }

    @Test
    @DisplayName("26 — a missing name or a phone that isn't an Egyptian mobile is refused, nothing created")
    void validation() {
        Long slot = fixtures.slot(coachId, 2);
        String coach = fixtures.tokenForCoach(coachId);
        assertThat(addExternal(coachId, slot, "", PHONE, coach).status()).isEqualTo(400);
        assertThat(addExternal(coachId, slot, "John", "12345", coach).status()).isEqualTo(400);
        assertThat(post("/api/coaches/" + coachId + "/external-bookings", coach, null,
                "{\"availabilitySlotId\":" + slot + ",\"clientName\":\"John\"}").status()).isEqualTo(400);
        assertThat(externalsOnSlot(slot)).isZero();
    }

    @Test
    @DisplayName("12 — coach A can't book into, edit or cancel on coach B's slot; a client can't at all")
    void coachAuthorization() {
        Long other = fixtures.coach();
        Long theirSlot = fixtures.slot(other, 3);
        String me = fixtures.tokenForCoach(coachId);

        // Their id in the path: OwnershipGuard. My id with their slot: the service.
        assertThat(addExternal(other, theirSlot, "John", PHONE, me).status()).isEqualTo(404);
        assertThat(addExternal(coachId, theirSlot, "John", PHONE, me).status()).isEqualTo(404);
        Long client = fixtures.client();
        assertThat(addExternal(coachId, fixtures.slot(coachId, 3), "John", PHONE, fixtures.tokenForClient(client))
                .status()).isIn(403, 404);
        assertThat(externalsOnSlot(theirSlot)).isZero();

        Long theirs = id(addExternal(other, theirSlot, "John", PHONE, fixtures.tokenForCoach(other)));
        assertThat(patch("/api/bookings/" + theirs + "/coach-cancel", me, null).status()).isIn(404, 409);
        assertThat(patch("/api/coaches/" + coachId + "/external-bookings/" + theirs, me,
                "{\"clientName\":\"Changed\",\"clientPhone\":\"" + PHONE + "\"}").status()).isEqualTo(404);
        assertThat(status(theirs)).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("16 — name and phone can be corrected; it stays EXTERNAL on the same seat with no payment")
    void editNameAndPhone() {
        Long slot = fixtures.slot(coachId, 2);
        String coach = fixtures.tokenForCoach(coachId);
        Long external = id(addExternal(coachId, slot, "Jon", PHONE, coach));

        HttpReply reply = patch("/api/coaches/" + coachId + "/external-bookings/" + external, coach,
                "{\"clientName\":\"John Smith\",\"clientPhone\":\"01212345678\"}");
        assertThat(reply.status()).isEqualTo(200);
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM bookings WHERE id = ?", external);
        assertThat(row.get("external_client_name")).isEqualTo("John Smith");
        assertThat(row.get("external_client_phone")).isEqualTo("01212345678");
        assertThat(row.get("booking_source")).isEqualTo("EXTERNAL");
        assertThat(row.get("payment_confirmation_status")).isEqualTo("NOT_APPLICABLE");
        assertThat(liveOnSlot(slot)).isEqualTo(1);
    }

    @Test
    @DisplayName("the coach's list shows it, marked EXTERNAL; FitLink-only actions refuse it")
    void inTheCoachListButNoFitLinkActions() {
        Long slot = fixtures.slot(coachId, 2);
        String coach = fixtures.tokenForCoach(coachId);
        Long external = id(addExternal(coachId, slot, "John Smith", PHONE, coach));

        JsonNode mine = find(parse(get("/api/bookings/coach/" + coachId, coach).body()), external);
        assertThat(mine.path("clientType").asText()).isEqualTo("EXTERNAL");
        assertThat(mine.path("lifecycleStatus").asText()).isEqualTo("UPCOMING");

        // Nothing to reschedule with, no plan to deliver, no note to keep.
        assertThat(post("/api/bookings/" + external + "/reschedule-requests", coach, null,
                "{\"proposedSlotId\":" + fixtures.slot(coachId, 2, DeliveryMode.IN_PERSON, LocalTime.of(14, 0))
                        + ",\"requestedBy\":\"COACH\",\"requesterProfileId\":" + coachId + "}").status())
                .isIn(404, 409);
        // Never completed (owner, 2026-09-24): completion clears money for
        // admin to send, and FitLink holds none for an external booking.
        assertThat(patch("/api/bookings/" + external + "/complete", coach, null).status()).isEqualTo(409);
        startsIn(external, -15);
        assertThat(patch("/api/bookings/" + external + "/complete", coach, null).status()).isEqualTo(409);
        assertThat(status(external)).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("15 — capacity 5 with 4 taken: two external requests at once, exactly one gets the seat")
    void racingForTheLastSeat() {
        Long slot = fixtures.slot(coachId, 5);
        bookFitLink(slot, 4);

        List<Attempt<BookingResponse>> attempts = race(2, () -> inTransaction(() ->
                bookingService.createExternalBooking(coachId,
                        new CreateExternalBookingRequest(slot, "Racer", PHONE))));
        assertThat(successes(attempts)).isEqualTo(1);
        assertThat(liveOnSlot(slot)).isEqualTo(5);
    }

    @Test
    @DisplayName("15 — a FitLink client and an external booking racing for the last seat: one wins, never 6/5")
    void racingAFitLinkClient() {
        Long slot = fixtures.slot(coachId, 5);
        bookFitLink(slot, 4);
        Long client = fixtures.client();

        List<Attempt<Object>> attempts = race(2, new java.util.concurrent.Callable<>() {
            private final java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
            @Override public Object call() {
                return turn.getAndIncrement() == 0
                        ? inTransaction(() -> bookingService.createExternalBooking(coachId,
                                new CreateExternalBookingRequest(slot, "Racer", PHONE)))
                        : inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                                client, slot, "IN_PERSON", null, null, null, null, false, false, "VISA")));
            }
        });
        assertThat(successes(attempts)).isEqualTo(1);
        assertThat(liveOnSlot(slot)).isEqualTo(5);
    }

    @Test
    @DisplayName("16 — a normal FitLink booking still pays, gets its QR code and tells the coach")
    void fitLinkBookingUnchanged() {
        Long slot = fixtures.slot(coachId, 2);
        Long booking = bookFitLink(slot, 1).get(0);
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM bookings WHERE id = ?", booking);
        assertThat(row.get("booking_source")).isEqualTo("FITLINK");
        assertThat(row.get("client_profile_id")).isNotNull();
        assertThat(row.get("payment_method")).isEqualTo("VISA");
        assertThat(row.get("payment_confirmation_status")).isEqualTo("CONFIRMED");
        assertThat(count("SELECT COUNT(*) FROM payments WHERE booking_id = ?", booking)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM qr_credentials WHERE booking_id = ?", booking)).isEqualTo(1);
    }

    @Test
    @DisplayName("22 — admin sees it as External with its phone; no refund, no strike on anyone")
    void adminSeesIt() {
        Long slot = fixtures.slot(coachId, 2);
        Long external = id(addExternal(coachId, slot, "John Smith", PHONE, fixtures.tokenForCoach(coachId)));
        String admin = fixtures.adminToken();

        JsonNode detail = parse(get("/api/admin/bookings/" + external, admin).body()).path("booking");
        assertThat(detail.path("bookingSource").asText()).isEqualTo("EXTERNAL");
        assertThat(detail.path("clientType").asText()).isEqualTo("EXTERNAL");
        assertThat(detail.path("kind").asText()).isEqualTo("EXTERNAL");
        assertThat(detail.path("paymentConfirmationStatus").asText()).isEqualTo("NOT_APPLICABLE");
        assertThat(detail.path("clientName").asText()).isEqualTo("John Smith");
        assertThat(detail.path("externalClientPhone").asText()).isEqualTo(PHONE);
        assertThat(detail.path("refundable").asBoolean()).isFalse();
        assertThat(detail.path("allowedTransitions").toString()).doesNotContain("COMPLETED", "ATTENDED");
        assertThat(patch("/api/admin/bookings/" + external + "/status", admin, "{\"status\":\"COMPLETED\"}")
                .status()).isEqualTo(409);
        assertThat(patch("/api/admin/bookings/" + external + "/status", admin, "{\"status\":\"ATTENDED\"}")
                .status()).isEqualTo(409);

        // Found by the typed name.
        JsonNode page = parse(get("/api/admin/bookings?q=john%20smith", admin).body());
        assertThat(StreamSupport.stream(page.path("items").spliterator(), false)
                .anyMatch(n -> n.path("id").asLong() == external)).isTrue();

        assertThat(patch("/api/admin/bookings/" + external + "/status", admin, "{\"status\":\"NO_SHOW\"}").status())
                .isEqualTo(200);
        assertThat(post("/api/admin/bookings/" + external + "/refund", admin, null, "{}").status()).isEqualTo(409);
        assertThat(patch("/api/admin/bookings/" + external + "/status", admin, "{\"status\":\"CANCELLED\"}").status())
                .isEqualTo(200);
        assertThat(liveOnSlot(slot)).isZero();
    }

    // ── gym classes ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("2 — class of 20 with 14 FitLink places: an external attendee makes it 15 taken, 5 free")
    void externalClassAttendee() {
        Long cls = fixtures.classSchedule(gymId, 20);
        registerFitLink(cls, 14);

        HttpReply reply = addAttendee(gymId, cls, "Jane Doe", PHONE, fixtures.tokenForGymManager(gymId));
        assertThat(reply.status()).isEqualTo(201);
        assertThat(available(cls)).isEqualTo(5);
        Long place = parse(reply.body()).path("registrationId").asLong();
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM class_registrations WHERE id = ?", place);
        assertThat(row.get("booking_source")).isEqualTo("EXTERNAL");
        assertThat(row.get("client_profile_id")).isNull();
        assertThat(row.get("payment_method")).isNull();
        assertThat(row.get("payment_confirmation_status")).isEqualTo("NOT_APPLICABLE");
        assertThat(count("SELECT COUNT(*) FROM payments WHERE class_registration_id = ?", place)).isZero();
        assertThat(count("SELECT COUNT(*) FROM qr_credentials WHERE class_registration_id = ?", place)).isZero();

        // On the roster, marked External, with the phone the gym typed.
        JsonNode roster = parse(get("/api/classes/" + cls + "/registrations", fixtures.tokenForGymManager(gymId)).body());
        JsonNode mine = StreamSupport.stream(roster.spliterator(), false)
                .filter(n -> n.path("registrationId").asLong() == place).findFirst().orElseThrow();
        assertThat(mine.path("clientType").asText()).isEqualTo("EXTERNAL");
        assertThat(mine.path("clientFullName").asText()).isEqualTo("Jane Doe");
        assertThat(mine.path("clientPhoneNumber").asText()).isEqualTo(PHONE);
        assertThat(roster.size()).isEqualTo(15);

        // Admin can't complete an external class place either.
        String admin = fixtures.adminToken();
        assertThat(patch("/api/admin/class-registrations/" + place + "/status", admin,
                "{\"status\":\"COMPLETED\"}").status()).isEqualTo(409);
    }

    @Test
    @DisplayName("4/21 — a full class refuses an external attendee, and a class full of externals refuses a client")
    void fullClassRefused() {
        Long cls = fixtures.classSchedule(gymId, 3);
        registerFitLink(cls, 1);
        String gym = fixtures.tokenForGymManager(gymId);
        assertThat(addAttendee(gymId, cls, "A", PHONE, gym).status()).isEqualTo(201);
        assertThat(addAttendee(gymId, cls, "B", PHONE, gym).status()).isEqualTo(201);
        assertThat(available(cls)).isZero();

        assertThat(addAttendee(gymId, cls, "C", PHONE, gym).status()).isEqualTo(409);
        assertThat(count("SELECT COUNT(*) FROM class_registrations WHERE class_schedule_id = ? "
                + "AND booking_source = 'EXTERNAL'", cls)).isEqualTo(2);

        Long late = fixtures.client();
        HttpReply refused = post("/api/classes/" + cls + "/registrations", fixtures.tokenForClient(late), null,
                "{\"clientProfileId\":" + late + ",\"paymentMethod\":\"VISA\"}");
        assertThat(refused.status()).isEqualTo(409);
        assertThat(available(cls)).isZero();
    }

    @Test
    @DisplayName("8 — the gym cancels an external attendee, even after the class started; the place comes back")
    void gymCancelsAnyTime() {
        Long cls = fixtures.classSchedule(gymId, 2);
        String gym = fixtures.tokenForGymManager(gymId);
        Long place = parse(addAttendee(gymId, cls, "Jane", PHONE, gym).body()).path("registrationId").asLong();
        assertThat(available(cls)).isEqualTo(1);
        classStartsIn(cls, -10);

        HttpReply cancel = patch("/api/gyms/" + gymId + "/classes/" + cls + "/external-registrations/" + place
                + "/cancel", gym, null);
        assertThat(cancel.status()).isEqualTo(204);
        assertThat(available(cls)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status FROM class_registrations WHERE id = ?", String.class, place))
                .isEqualTo("CANCELLED");
        // A second press changes nothing — the place isn't given back twice.
        patch("/api/gyms/" + gymId + "/classes/" + cls + "/external-registrations/" + place + "/cancel", gym, null);
        assertThat(available(cls)).isEqualTo(2);
    }

    @Test
    @DisplayName("13 — another gym can't add to, edit or cancel on this gym's class")
    void gymAuthorization() {
        Long cls = fixtures.classSchedule(gymId, 5);
        Long otherGym = fixtures.gym();
        String them = fixtures.tokenForGymManager(otherGym);

        assertThat(addAttendee(gymId, cls, "X", PHONE, them).status()).isEqualTo(404);
        assertThat(addAttendee(otherGym, cls, "X", PHONE, them).status()).isEqualTo(404);
        assertThat(available(cls)).isEqualTo(5);

        Long place = parse(addAttendee(gymId, cls, "Jane", PHONE, fixtures.tokenForGymManager(gymId)).body())
                .path("registrationId").asLong();
        assertThat(patch("/api/gyms/" + otherGym + "/classes/" + cls + "/external-registrations/" + place
                + "/cancel", them, null).status()).isEqualTo(404);
        assertThat(patch("/api/gyms/" + otherGym + "/classes/" + cls + "/external-registrations/" + place, them,
                "{\"clientName\":\"Y\",\"clientPhone\":\"" + PHONE + "\"}").status()).isEqualTo(404);
        assertThat(available(cls)).isEqualTo(4);
        // A coach can't either: the route is the gym's.
        assertThat(addAttendee(gymId, cls, "X", PHONE, fixtures.tokenForCoach(coachId)).status()).isIn(403, 404);
    }

    @Test
    @DisplayName("15 — a client and an external attendee racing for a class's last place: one wins")
    void racingForTheLastClassPlace() {
        Long cls = fixtures.classSchedule(gymId, 2);
        registerFitLink(cls, 1);
        Long client = fixtures.client();

        List<Attempt<Object>> attempts = race(2, new java.util.concurrent.Callable<>() {
            private final java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
            @Override public Object call() {
                if (turn.getAndIncrement() == 0) {
                    return inTransaction(() -> registrationService.addExternalAttendee(gymId, cls, "Racer", PHONE));
                }
                inTransaction(() -> registrationService.register(cls, client, null, "VISA", null));
                return "registered";
            }
        });
        assertThat(successes(attempts)).isEqualTo(1);
        assertThat(available(cls)).isZero();
        assertThat(count("SELECT COUNT(*) FROM class_registrations WHERE class_schedule_id = ? "
                + "AND status = 'REGISTERED'", cls)).isEqualTo(2);
    }

    @Test
    @DisplayName("the gym calling a class off closes its external places too, with nothing to refund or tell")
    void deactivationClosesExternalPlaces() {
        Long cls = fixtures.classSchedule(gymId, 3);
        String gym = fixtures.tokenForGymManager(gymId);
        Long place = parse(addAttendee(gymId, cls, "Jane", PHONE, gym).body()).path("registrationId").asLong();
        long notifications = count("SELECT COUNT(*) FROM notifications");

        assertThat(patch("/api/gyms/" + gymId + "/classes/" + cls + "/deactivate", gym, null).status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT status FROM class_registrations WHERE id = ?", String.class, place))
                .isEqualTo("CANCELLED");
        assertThat(count("SELECT COUNT(*) FROM notifications")).isEqualTo(notifications);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** {@code n} FitLink clients, each booking one seat by card. */
    private List<Long> bookFitLink(Long slot, int n) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Long client = fixtures.client();
            ids.add(inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                    client, slot, "IN_PERSON", null, null, null, null, false, false, "VISA"))).id());
        }
        return ids;
    }

    private void registerFitLink(Long cls, int n) {
        for (int i = 0; i < n; i++) {
            Long client = fixtures.client();
            inTransaction(() -> registrationService.register(cls, client, null, "VISA", null));
        }
    }

    private HttpReply addExternal(Long coach, Long slot, String name, String phone, String token) {
        return post("/api/coaches/" + coach + "/external-bookings", token, null,
                "{\"availabilitySlotId\":" + slot + ",\"clientName\":\"" + name + "\",\"clientPhone\":\"" + phone + "\"}");
    }

    private HttpReply addAttendee(Long gym, Long cls, String name, String phone, String token) {
        return post("/api/gyms/" + gym + "/classes/" + cls + "/external-registrations", token, null,
                "{\"clientName\":\"" + name + "\",\"clientPhone\":\"" + phone + "\"}");
    }

    /** The slot as the coach's public calendar gives it to any signed-in client. */
    private JsonNode slotAsClientSeesIt(Long slot) {
        HttpReply reply = get("/api/coaches/" + coachId + "/availability/all", fixtures.tokenForClient(fixtures.client()));
        assertThat(reply.status()).isEqualTo(200);
        return StreamSupport.stream(parse(reply.body()).spliterator(), false)
                .filter(n -> n.path("id").asLong() == slot).findFirst().orElseThrow();
    }

    private List<Long> slotIds(HttpReply reply) {
        assertThat(reply.status()).isEqualTo(200);
        List<Long> out = new ArrayList<>();
        parse(reply.body()).forEach(n -> out.add(n.path("id").asLong()));
        return out;
    }

    private int liveOnSlot(Long slot) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM bookings WHERE availability_slot_id = ? "
                + "AND status <> 'CANCELLED'", Integer.class, slot);
    }

    private int externalsOnSlot(Long slot) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM bookings WHERE availability_slot_id = ? "
                + "AND booking_source = 'EXTERNAL'", Integer.class, slot);
    }

    private int available(Long cls) {
        return jdbc.queryForObject("SELECT available_slots FROM class_schedules WHERE id = ?", Integer.class, cls);
    }

    private String status(Long booking) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, booking);
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private void startsIn(Long booking, long minutes) {
        LocalDateTime start = LocalDateTime.now().plusMinutes(minutes);
        jdbc.update("UPDATE bookings SET scheduled_start = ?, scheduled_end = ? WHERE id = ?",
                start, start.plusMinutes(90), booking);
    }

    private void classStartsIn(Long cls, long minutes) {
        LocalDateTime start = LocalDateTime.now().plusMinutes(minutes);
        LocalDateTime end = start.plusMinutes(90);
        if (!end.toLocalDate().equals(start.toLocalDate())) { start = start.minusHours(3); end = start.plusMinutes(90); }
        jdbc.update("UPDATE class_schedules SET class_date = ?, start_time = ?, end_time = ? WHERE id = ?",
                start.toLocalDate(), start.toLocalTime(), end.toLocalTime(), cls);
    }

    private Long id(HttpReply reply) {
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return parse(reply.body()).path("id").asLong();
    }

    private JsonNode find(JsonNode list, Long id) {
        return StreamSupport.stream(list.spliterator(), false)
                .filter(n -> n.path("id").asLong() == id).findFirst().orElseThrow();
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
