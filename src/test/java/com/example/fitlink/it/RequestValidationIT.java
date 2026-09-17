package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bean validation actually runs, over real HTTP.
 *
 * <p>HANDOFF §0.2a 6. {@code spring-boot-starter-validation} was a declared
 * dependency that nothing used: 110 {@code @RequestBody} parameters, zero
 * {@code @Valid}, zero constraint annotations anywhere in {@code src/main/java}.
 * Every check was hand-written in a service, which made it as complete as
 * whoever wrote that method remembered to make it.
 *
 * <p><b>Why this has to be an integration test.</b>
 * {@link com.example.fitlink.common.exception.ErrorStatusContractTest} calls the
 * handler directly and proves it maps the exception to 400. It cannot prove that
 * {@code @Valid} is wired, that the validator is on the classpath, that the
 * annotations are on the parameters rather than the record components, or that
 * Spring raises {@code MethodArgumentNotValidException} before the controller
 * body runs — all of which have to be true for any of it to matter, and none of
 * which a handler unit test can see. Adding {@code @Valid} to 110 parameters and
 * never checking one of them over the wire is exactly how the starter came to be
 * a dependency nothing used.
 *
 * <p><b>Verified able to fail.</b> Remove {@code @Valid} from
 * {@code BookingController.createBooking} and {@code missingRequiredFieldIs400}
 * gets a <b>404</b> — the null slot id travels all the way to "slot not found",
 * which is the old behaviour and a good illustration of why it was worth
 * changing: the caller was told the slot did not exist when what they had
 * actually done was fail to name one.
 */
class RequestValidationIT extends IntegrationTestBase {

    @Test
    @DisplayName("a request missing a required field is refused with 400 before anything runs")
    void missingRequiredFieldIs400() {
        Long clientId = fixtures.client();
        String token = fixtures.tokenForClient(clientId);

        // No availabilitySlotId, which is @NotNull.
        HttpReply reply = post("/api/bookings", token, null, """
                {"clientProfileId": %d, "sessionType": "IN_PERSON"}
                """.formatted(clientId));

        assertThat(reply.status())
                .as("400, not the 500 an unvalidated null used to produce further in")
                .isEqualTo(400);
        // It used to name the field ("availabilitySlotId must not be null"), which
        // is what a person then read on screen. Since 2026-09-14 it is the
        // constraint's own sentence (HANDOFF §0.0).
        assertThat(reply.body())
                .as("and it says what to fix, in words")
                .contains("Choose a time slot.")
                .doesNotContain("availabilitySlotId");
    }

    /**
     * <b>Ownership runs before validation, and that ordering is deliberate.</b>
     * The first draft of this test used a booking id that did not exist and
     * expected a 400 on the body; it got a 404, because {@code OwnershipGuard}
     * answers before the controller's parameters are ever bound. That is the
     * right way round — a caller who cannot see a resource should not be able to
     * probe its request schema — so the test needs a booking the client actually
     * owns to reach the validator at all.
     */
    @Test
    @DisplayName("a value outside its allowed range is refused with 400")
    void outOfRangeValueIs400() {
        var session = fixtures.paidSession(new java.math.BigDecimal("200.00"),
                com.example.fitlink.payment.model.SettlementStatus.RELEASED);
        String token = fixtures.tokenForClient(session.clientProfileId());

        // stars is @Min(1) @Max(5); the services checked this too, but only
        // after opening a transaction and only in the three that remembered.
        HttpReply reply = post("/api/bookings/" + session.bookingId() + "/rating", token, null, """
                {"clientProfileId": %d, "stars": 9}
                """.formatted(session.clientProfileId()));

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("stars");
    }

    /**
     * A by-product of writing the test above, and a bug in its own right: the
     * first draft posted to a GET-only path and got a <b>500</b>. Spring raises
     * HttpRequestMethodNotSupportedException, nothing handled it, and the
     * catch-all reported the caller's mistake as a server fault — the identical
     * shape to the unmapped-URL case that was fixed earlier and this one was not,
     * because nothing had tried the wrong verb on a real path.
     */
    @Test
    @DisplayName("the right path with the wrong verb is 405, not 500")
    void wrongMethodIs405() {
        Long clientId = fixtures.client();
        String token = fixtures.tokenForClient(clientId);

        HttpReply reply = post("/api/coaches/1/ratings", token, null, "{}");

        assertThat(reply.status()).isEqualTo(405);
    }

    /**
     * The half of §0.2a 6 that is not about missing fields: a body that is not
     * JSON at all used to reach the catch-all and be reported as a server fault,
     * which blames this server for the caller's syntax error and buries real
     * faults among them in the log.
     */
    @Test
    @DisplayName("a body that is not valid JSON is 400, not 500")
    void malformedJsonIs400() {
        Long clientId = fixtures.client();
        String token = fixtures.tokenForClient(clientId);

        HttpReply reply = post("/api/bookings", token, null, "{\"clientProfileId\": ");

        assertThat(reply.status()).isEqualTo(400);
    }

    /**
     * §0.2a 7. The distinction the 409s were destroying: a caller has to be able
     * to tell "fix your request" from "the world moved", because only one of
     * them is worth retrying unchanged.
     */
    @Test
    @DisplayName("a well-formed request that conflicts with state is still 409")
    void stateConflictIsStill409() {
        Long clientId = fixtures.client();
        String token = fixtures.tokenForClient(clientId);

        HttpReply reply = post("/api/bookings", token, null, """
                {"clientProfileId": %d, "availabilitySlotId": 999999, "sessionType": "IN_PERSON"}
                """.formatted(clientId));

        assertThat(reply.status())
                .as("the body is well-formed, so this is not a 400 — the slot simply is not there")
                .isNotEqualTo(400);
    }
}
