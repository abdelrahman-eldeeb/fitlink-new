package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateTemplateRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.ExerciseItem;
import com.example.fitlink.workout.repository.WorkoutTemplateRepository;
import com.example.fitlink.workout.service.WorkoutTemplateService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a coach puts on sale and keeps for reuse, over real HTTP.
 *
 * <p>From the coach click-through of 2026-09-15 (HANDOFF §0.0): package create
 * checked only a session count or duration, so a 0 EGP package could be made
 * from the screen; a workout template saved an exercise with no name; and a
 * template could never be deleted. Adding the delete turned up one more: the
 * template id for apply-template travels in the body, which OwnershipGuard
 * never reads, and the service looked it up without asking whose it was.
 */
class CoachCatalogueIT extends IntegrationTestBase {

    @Autowired
    private WorkoutTemplateService workoutTemplateService;

    @Autowired
    private WorkoutTemplateRepository workoutTemplateRepository;

    @Test
    @DisplayName("a package priced at 0 EGP is refused with 400")
    void freePackageIs400() {
        Long coachId = fixtures.coach();

        HttpReply reply = post("/api/coaches/" + coachId + "/packages", fixtures.tokenForCoach(coachId), null, """
                {"name": "Free month", "packageType": "TIME_BASED", "durationDays": 30,
                 "price": 0, "deliveryMode": "IN_PERSON"}
                """);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("more than 0 EGP");
    }

    @Test
    @DisplayName("a package with no type is 400, not the 500 PackageType.valueOf threw")
    void packageWithoutTypeIs400() {
        Long coachId = fixtures.coach();

        HttpReply reply = post("/api/coaches/" + coachId + "/packages", fixtures.tokenForCoach(coachId), null, """
                {"name": "Ten sessions", "sessionCount": 10, "price": 1500, "deliveryMode": "IN_PERSON"}
                """);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("a number of sessions or a period of time");
    }

    @Test
    @DisplayName("a template with an unnamed exercise is refused, and nothing is saved")
    void unnamedExerciseIs400() {
        Long coachId = fixtures.coach();

        HttpReply reply = post("/api/coaches/" + coachId + "/workout-templates", fixtures.tokenForCoach(coachId),
                null, """
                {"name": "Push day",
                 "exercises": [{"name": "  ", "sets": 3, "reps": 10, "restSeconds": 60, "orderIndex": 1}]}
                """);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("Give every exercise a name.");
        assertThat(workoutTemplateRepository.findByCoachIdOrderByCreatedAtDesc(coachId)).isEmpty();
    }

    @Test
    @DisplayName("a coach deletes their own template")
    void ownerDeletesTemplate() {
        Long coachId = fixtures.coach();
        Long templateId = template(coachId);

        HttpReply reply = delete("/api/coaches/" + coachId + "/workout-templates/" + templateId,
                fixtures.tokenForCoach(coachId));

        assertThat(reply.status()).isEqualTo(204);
        assertThat(workoutTemplateRepository.findById(templateId)).isEmpty();
    }

    @Test
    @DisplayName("another coach cannot delete it, even through their own coach id")
    void anotherCoachCannotDeleteTemplate() {
        Long owner = fixtures.coach();
        Long other = fixtures.coach();
        Long templateId = template(owner);

        HttpReply reply = delete("/api/coaches/" + other + "/workout-templates/" + templateId,
                fixtures.tokenForCoach(other));

        assertThat(reply.status())
                .as("OwnershipGuard answers for the nested templateId, before the controller runs")
                .isEqualTo(404);
        assertThat(workoutTemplateRepository.findById(templateId)).isPresent();
    }

    @Test
    @DisplayName("another coach cannot apply it to their own client's session")
    void anotherCoachCannotApplyTemplate() {
        Long owner = fixtures.coach();
        Long other = fixtures.coach();
        Long templateId = template(owner);
        var session = fixtures.paidSessionFor(other, new BigDecimal("200.00"),
                SettlementStatus.HELD, LocalTime.of(10, 0));

        HttpReply reply = post("/api/coaches/" + other + "/bookings/" + session.bookingId()
                        + "/workout-plan/apply-template",
                fixtures.tokenForCoach(other), null, "{\"templateId\": " + templateId + "}");

        assertThat(reply.status())
                .as("the path is all the other coach's own, so only the service can refuse this")
                .isEqualTo(409);
        assertThat(reply.body()).contains("doesn't belong to you");
    }

    private Long template(Long coachProfileId) {
        return workoutTemplateService.createTemplate(coachProfileId, new CreateTemplateRequest(
                "IT Template", List.of(new ExerciseItem("Squat", 3, 10, 60, null, 1)))).id();
    }
}
