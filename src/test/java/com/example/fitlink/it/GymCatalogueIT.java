package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a gym sells, schedules and pays its coaches, over real HTTP.
 *
 * <p>From the gym click-through of 2026-09-16 (HANDOFF §0.0):
 * <ul>
 *   <li>A membership tier validated nothing, and a free tier was created from
 *       the screen. The owner's rule is that a tier costs more than 1 EGP.</li>
 *   <li>A class capacity of 0 reached the column's CHECK and answered 500.</li>
 *   <li>Save Split and Remove coach answered an empty 404, because
 *       {@code OwnershipGuard} let a gym reach its own coach only on routes it
 *       had listed, and these two were not on the list.</li>
 * </ul>
 */
class GymCatalogueIT extends IntegrationTestBase {

    @Autowired
    private ClassScheduleRepository classScheduleRepository;

    @Autowired
    private CoachProfileRepository coachProfileRepository;

    @Test
    @DisplayName("a membership tier at 1 EGP is refused; just above it is not")
    void tierMustCostMoreThanOne() {
        Long gymId = fixtures.gym();
        String token = fixtures.tokenForGymManager(gymId);

        HttpReply one = post("/api/gyms/" + gymId + "/membership-tiers", token, null, """
                {"name": "One pound", "price": 1.00, "durationDays": 30}
                """);
        HttpReply justAbove = post("/api/gyms/" + gymId + "/membership-tiers", token, null, """
                {"name": "Just above", "price": 1.01, "durationDays": 30}
                """);

        assertThat(one.status()).isEqualTo(400);
        assertThat(one.body()).contains("more than 1 EGP");
        assertThat(justAbove.status()).isEqualTo(201);
    }

    @Test
    @DisplayName("a membership tier with no name or duration is 400, not saved")
    void tierNeedsNameAndDuration() {
        Long gymId = fixtures.gym();

        HttpReply reply = post("/api/gyms/" + gymId + "/membership-tiers", fixtures.tokenForGymManager(gymId), null, """
                {"name": " ", "price": 500}
                """);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("Give the membership tier a name.")
                .contains("Set how many days the membership lasts.");
    }

    @Test
    @DisplayName("a class capacity of 0 is a 400 with a reason, and the class keeps its capacity")
    void zeroCapacityIs400() {
        Long gymId = fixtures.gym();
        Long classId = fixtures.classSchedule(gymId, 10);

        HttpReply reply = patch("/api/classes/" + classId + "/slots?totalSlots=0",
                fixtures.tokenForGymManager(gymId), null);

        assertThat(reply.status()).as("was a 500 from the CHECK constraint").isEqualTo(400);
        assertThat(reply.body()).contains("at least 1 place");
        assertThat(classScheduleRepository.findById(classId).orElseThrow().getTotalSlots()).isEqualTo(10);
    }

    @Test
    @DisplayName("scheduling a class with 0 places is a 400 too")
    void zeroPlacesAtCreateIs400() {
        Long gymId = fixtures.gym();

        HttpReply reply = post("/api/gyms/" + gymId + "/classes", fixtures.tokenForGymManager(gymId), null, """
                {"className": "Nobody", "classDate": "%s", "startTime": "10:00", "endTime": "11:00",
                 "totalSlots": 0, "priceEgp": 100}
                """.formatted(LocalDate.now().plusDays(30)));

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("at least 1 place");
    }

    @Test
    @DisplayName("a gym sets what its own coach keeps of a session")
    void gymSetsItsCoachsShare() {
        Long gymId = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);

        HttpReply reply = patch("/api/gyms/" + gymId + "/coaches/" + coachId + "/session-share",
                fixtures.tokenForGymManager(gymId), """
                {"coachSharePercentage": 60}
                """);

        assertThat(reply.status()).as("was an empty 404 from OwnershipGuard").isEqualTo(200);
    }

    @Test
    @DisplayName("a gym lets its own coach go")
    void gymRemovesItsCoach() {
        Long gymId = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);

        HttpReply reply = patch("/api/gyms/" + gymId + "/coaches/" + coachId + "/remove",
                fixtures.tokenForGymManager(gymId), null);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(coachProfileRepository.findById(coachId).orElseThrow().getAffiliatedGym()).isNull();
    }

    @Test
    @DisplayName("but not another gym's coach, through its own gym id")
    void notAnotherGymsCoach() {
        Long employer = fixtures.gym();
        Long otherGym = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, employer);
        String otherToken = fixtures.tokenForGymManager(otherGym);

        HttpReply share = patch("/api/gyms/" + otherGym + "/coaches/" + coachId + "/session-share",
                otherToken, "{\"coachSharePercentage\": 90}");
        HttpReply remove = patch("/api/gyms/" + otherGym + "/coaches/" + coachId + "/remove", otherToken, null);

        assertThat(share.status()).isEqualTo(404);
        assertThat(remove.status()).isEqualTo(404);
        assertThat(coachProfileRepository.findById(coachId).orElseThrow().getAffiliatedGym()).isNotNull();
    }
}
