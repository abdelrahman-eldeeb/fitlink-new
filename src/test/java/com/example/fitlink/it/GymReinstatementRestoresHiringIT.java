package com.example.fitlink.it;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.gym.dto.GymDtos.ReviewApplicationRequest;
import com.example.fitlink.gym.service.CoachApplicationService;
import com.example.fitlink.invitation.dto.InvitationDtos.RespondInvitationRequest;
import com.example.fitlink.invitation.dto.InvitationDtos.SendInvitationRequest;
import com.example.fitlink.invitation.service.GymInvitationService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.user.service.SuspensionExpiryScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decision 2026-09-20: <b>once reinstated, everything goes back to
 * normal</b> — for a gym, its hiring.
 *
 * <ul>
 *   <li>Positions the suspension closed reopen. One the gym closed itself
 *       stays closed.</li>
 *   <li>Invitations and applications the suspension withdrew are pending
 *       again, and their coaches are told. Not when that no longer makes sense:
 *       a coach who has since joined a gym is not handed an offer back, and an
 *       application to a position that is not open stays withdrawn.</li>
 *   <li>Both ways a suspension ends — an admin lifting it, or a timed one
 *       running out — do the same.</li>
 *   <li>It holds any number of times: reinstating twice restores once, and a
 *       second suspension withdraws and restores again.</li>
 *   <li>A withdrawn invitation no longer blocks the gym inviting the same
 *       coach to the same position again.</li>
 * </ul>
 */
class GymReinstatementRestoresHiringIT extends IntegrationTestBase {

    enum Lift { ADMIN, EXPIRY }

    @Autowired private GymInvitationService gymInvitationService;
    @Autowired private CoachApplicationService coachApplicationService;
    @Autowired private SuspensionExpiryScheduler suspensionExpiryScheduler;

    private Long gym;

    @BeforeEach
    void approvedGym() {
        gym = fixtures.gym();
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private Long manager() {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
    }

    /** Suspended for a day either way, so both lifts start from the same state. */
    private void suspendGym() {
        var reply = patch("/api/admin/users/" + manager() + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"it\",\"durationDays\":1}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private void reinstate(Lift lift) {
        if (lift == Lift.ADMIN) {
            var reply = patch("/api/admin/users/" + manager() + "/status", fixtures.adminToken(),
                    "{\"status\":\"ACTIVE\"}");
            assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        } else {
            jdbc.update("UPDATE users SET suspended_until = now() - interval '1 minute' WHERE id = ?", manager());
            suspensionExpiryScheduler.reactivateExpiredSuspensions();
        }
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, manager()))
                .isEqualTo("ACTIVE");
    }

    private Long position(String status) {
        return jdbc.queryForObject("INSERT INTO gym_positions (gym_id, title, status) VALUES (?, 'IT Coach', ?) "
                + "RETURNING id", Long.class, gym, status);
    }

    private Long application(Long position, Long coach, String status) {
        return jdbc.queryForObject("INSERT INTO coach_applications (gym_position_id, coach_profile_id, status) "
                + "VALUES (?, ?, ?) RETURNING id", Long.class, position, coach, status);
    }

    private Long invitation(Long coach, Long position, String status) {
        return jdbc.queryForObject("INSERT INTO gym_invitations (gym_id, coach_profile_id, position_id, status) "
                + "VALUES (?, ?, ?, ?) RETURNING id", Long.class, gym, coach, position, status);
    }

    private String status(String table, Long id) {
        return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id = ?", String.class, id);
    }

    private long told(Long coachProfile, String key) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications n JOIN coach_profiles c ON c.user_id = n.user_id "
                + "WHERE c.id = ? AND n.message_key = ?", Long.class, coachProfile, key);
    }

    // ── restore ───────────────────────────────────────────────────────────

    @ParameterizedTest(name = "{0}")
    @EnumSource(Lift.class)
    @DisplayName("reinstated: what the suspension closed and withdrew is open and pending again, its coaches told; the rest is untouched")
    void restoresWhatTheSuspensionChanged(Lift lift) {
        Long open = position("OPEN");
        Long closedByGym = position("CLOSED");
        Long applicant = fixtures.coach();
        Long pendingApp = application(open, applicant, "PENDING");
        Long hired = fixtures.coach();
        Long acceptedApp = application(open, hired, "ACCEPTED");
        Long invited = fixtures.coach();
        Long pendingInv = invitation(invited, open, "PENDING");
        Long invitedGenerally = fixtures.coach();
        Long generalInv = invitation(invitedGenerally, null, "PENDING");
        Long declined = fixtures.coach();
        Long declinedInv = invitation(declined, null, "DECLINED");

        suspendGym();
        assertThat(status("gym_positions", open)).isEqualTo("CLOSED");
        reinstate(lift);

        assertThat(status("gym_positions", open)).isEqualTo("OPEN");
        assertThat(status("gym_positions", closedByGym)).isEqualTo("CLOSED");
        assertThat(status("coach_applications", pendingApp)).isEqualTo("PENDING");
        assertThat(status("gym_invitations", pendingInv)).isEqualTo("PENDING");
        assertThat(status("gym_invitations", generalInv)).isEqualTo("PENDING");
        assertThat(status("coach_applications", acceptedApp)).isEqualTo("ACCEPTED");
        assertThat(status("gym_invitations", declinedInv)).isEqualTo("DECLINED");

        assertThat(told(applicant, "hiring.applicationRestoredGymReinstated")).isEqualTo(1L);
        assertThat(told(invited, "invitation.restoredGymReinstated")).isEqualTo(1L);
        assertThat(told(invitedGenerally, "invitation.restoredGymReinstated")).isEqualTo(1L);
        assertThat(told(hired, "hiring.applicationRestoredGymReinstated")).isZero();
        assertThat(told(declined, "invitation.restoredGymReinstated")).isZero();
    }

    @Test
    @DisplayName("a restored invitation can be accepted, and a restored application reviewed")
    void restoredCanBeAnswered() {
        Long open = position("OPEN");
        Long applicant = fixtures.coach();
        Long app = application(open, applicant, "PENDING");
        Long invited = fixtures.coach();
        Long inv = invitation(invited, null, "PENDING");
        suspendGym();

        // While suspended they are withdrawn, and cannot be answered.
        assertThatThrownBy(() -> inTransaction(() -> gymInvitationService.respond(inv,
                new RespondInvitationRequest("ACCEPTED"))))
                .isInstanceOf(ConflictException.class);

        reinstate(Lift.ADMIN);

        inTransaction(() -> gymInvitationService.respond(inv, new RespondInvitationRequest("ACCEPTED")));
        inTransaction(() -> coachApplicationService.review(app, new ReviewApplicationRequest("ACCEPTED")));
        assertThat(status("gym_invitations", inv)).isEqualTo("ACCEPTED");
        assertThat(status("coach_applications", app)).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("SELECT affiliated_gym_id FROM coach_profiles WHERE id = ?",
                Long.class, applicant)).isEqualTo(gym);
    }

    @Test
    @DisplayName("a coach who joined another gym meanwhile gets neither the invitation nor the application back")
    void coachWhoMovedOnIsNotHandedItBack() {
        Long open = position("OPEN");
        Long applicant = fixtures.coach();
        Long app = application(open, applicant, "PENDING");
        Long invited = fixtures.coach();
        Long inv = invitation(invited, open, "PENDING");
        suspendGym();
        Long elsewhere = fixtures.gym();
        fixtures.affiliate(applicant, elsewhere);
        fixtures.affiliate(invited, elsewhere);

        reinstate(Lift.EXPIRY);

        assertThat(status("gym_positions", open)).isEqualTo("OPEN");
        assertThat(status("coach_applications", app)).isEqualTo("WITHDRAWN");
        assertThat(status("gym_invitations", inv)).isEqualTo("WITHDRAWN");
        assertThat(told(applicant, "hiring.applicationRestoredGymReinstated")).isZero();
        assertThat(told(invited, "invitation.restoredGymReinstated")).isZero();

        // Decided once, at that reinstatement: a later suspension and
        // reinstatement does not dig it up again.
        jdbc.update("UPDATE coach_profiles SET affiliated_gym_id = NULL WHERE id IN (?, ?)", applicant, invited);
        suspendGym();
        reinstate(Lift.ADMIN);
        assertThat(status("coach_applications", app)).isEqualTo("WITHDRAWN");
        assertThat(status("gym_invitations", inv)).isEqualTo("WITHDRAWN");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Lift.class)
    @DisplayName("idempotent: reinstating twice restores once; suspending again withdraws again and reinstating restores again")
    void idempotent(Lift lift) {
        Long open = position("OPEN");
        Long invited = fixtures.coach();
        Long inv = invitation(invited, open, "PENDING");
        Long applicant = fixtures.coach();
        Long app = application(open, applicant, "PENDING");

        suspendGym();
        reinstate(lift);
        // Already active: not a reinstatement, nothing more happens.
        var again = patch("/api/admin/users/" + manager() + "/status", fixtures.adminToken(),
                "{\"status\":\"ACTIVE\"}");
        assertThat(again.status()).as(again.body()).isEqualTo(200);
        suspensionExpiryScheduler.reactivateExpiredSuspensions();
        assertThat(told(invited, "invitation.restoredGymReinstated")).isEqualTo(1L);
        assertThat(told(applicant, "hiring.applicationRestoredGymReinstated")).isEqualTo(1L);

        suspendGym();
        assertThat(status("gym_positions", open)).isEqualTo("CLOSED");
        assertThat(status("gym_invitations", inv)).isEqualTo("WITHDRAWN");
        assertThat(status("coach_applications", app)).isEqualTo("WITHDRAWN");

        reinstate(lift);
        assertThat(status("gym_positions", open)).isEqualTo("OPEN");
        assertThat(status("gym_invitations", inv)).isEqualTo("PENDING");
        assertThat(status("coach_applications", app)).isEqualTo("PENDING");
        assertThat(told(invited, "invitation.restoredGymReinstated")).isEqualTo(2L);
        assertThat(told(applicant, "hiring.applicationRestoredGymReinstated")).isEqualTo(2L);
    }

    // ── re-inviting ───────────────────────────────────────────────────────

    @Test
    @DisplayName("a withdrawn invitation does not stop the gym inviting that coach to that position again")
    void withdrawnDoesNotBlockReinvite() {
        Long open = position("OPEN");
        Long coach = fixtures.coach();
        // Withdrawn and not the suspension's to give back (withdrawn before
        // there was a marker, or the coach had moved on at reinstatement).
        Long old = invitation(coach, open, "WITHDRAWN");

        var sent = inTransaction(() -> gymInvitationService.send(gym,
                new SendInvitationRequest(coach, open, "come back")));

        assertThat(sent.id()).isNotEqualTo(old);
        assertThat(status("gym_invitations", sent.id())).isEqualTo("PENDING");
        assertThat(status("gym_invitations", old)).isEqualTo("WITHDRAWN");

        // A live invitation for the same position still blocks a duplicate.
        assertThatThrownBy(() -> inTransaction(() -> gymInvitationService.send(gym,
                new SendInvitationRequest(coach, open, "again"))))
                .isInstanceOf(ConflictException.class);
    }
}
