package com.example.fitlink.it;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.gym.dto.GymDtos.ReviewApplicationRequest;
import com.example.fitlink.gym.service.CoachApplicationService;
import com.example.fitlink.invitation.dto.InvitationDtos.RespondInvitationRequest;
import com.example.fitlink.invitation.service.GymInvitationService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.user.service.SuspensionExpiryScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decisions 2026-09-19 on a gym's suspension and reinstatement.
 *
 * <p><b>A suspended gym interacts with no one — hiring included.</b> On
 * suspension its open positions are closed, its pending invitations to coaches
 * and the pending applications to its positions are WITHDRAWN, and every coach
 * with one of those is told. Nothing already decided (an accepted invitation or
 * application) is touched, and a withdrawn one can no longer be answered or
 * reviewed. Reinstatement reopens none of it: the gym posts and invites again.
 *
 * <p><b>Reinstating a gym tells its coaches in-person training is back.</b>
 * Every affiliated coach is notified, whether an admin lifted the suspension or
 * it ran out on its own. Reactivating a gym that was not suspended says nothing.
 */
class GymSuspensionClosesHiringIT extends IntegrationTestBase {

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

    private void suspendGym() {
        var reply = patch("/api/admin/users/" + manager() + "/suspend", fixtures.adminToken(), "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private void reinstateGym() {
        var reply = patch("/api/admin/users/" + manager() + "/status", fixtures.adminToken(),
                "{\"status\":\"ACTIVE\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private Long position(String status) {
        return jdbc.queryForObject("INSERT INTO gym_positions (gym_id, title, status) VALUES (?, 'IT Coach', ?) "
                + "RETURNING id", Long.class, gym, status);
    }

    private Long application(Long position, Long coach, String status) {
        return jdbc.queryForObject("INSERT INTO coach_applications (gym_position_id, coach_profile_id, status) "
                + "VALUES (?, ?, ?) RETURNING id", Long.class, position, coach, status);
    }

    private Long invitation(Long coach, String status) {
        return jdbc.queryForObject("INSERT INTO gym_invitations (gym_id, coach_profile_id, status) "
                + "VALUES (?, ?, ?) RETURNING id", Long.class, gym, coach, status);
    }

    private String status(String table, Long id) {
        return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id = ?", String.class, id);
    }

    private long told(Long coachProfile, String key) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications n JOIN coach_profiles c ON c.user_id = n.user_id "
                + "WHERE c.id = ? AND n.message_key = ?", Long.class, coachProfile, key);
    }

    // ── hiring ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("gym suspended: open positions close, pending invitations and applications are withdrawn and their coaches told")
    void hiringClosed() {
        Long open = position("OPEN");
        Long applicant = fixtures.coach();
        Long pendingApp = application(open, applicant, "PENDING");
        Long hired = fixtures.coach();
        Long acceptedApp = application(open, hired, "ACCEPTED");
        Long invited = fixtures.coach();
        Long pendingInv = invitation(invited, "PENDING");
        Long declined = fixtures.coach();
        Long declinedInv = invitation(declined, "DECLINED");
        // Another gym's hiring is not this suspension's business.
        Long otherGym = fixtures.gym();
        Long otherPosition = jdbc.queryForObject("INSERT INTO gym_positions (gym_id, title, status) "
                + "VALUES (?, 'IT Coach', 'OPEN') RETURNING id", Long.class, otherGym);

        suspendGym();

        assertThat(status("gym_positions", open)).isEqualTo("CLOSED");
        assertThat(status("coach_applications", pendingApp)).isEqualTo("WITHDRAWN");
        assertThat(status("gym_invitations", pendingInv)).isEqualTo("WITHDRAWN");
        assertThat(status("coach_applications", acceptedApp)).isEqualTo("ACCEPTED");
        assertThat(status("gym_invitations", declinedInv)).isEqualTo("DECLINED");
        assertThat(status("gym_positions", otherPosition)).isEqualTo("OPEN");

        assertThat(told(applicant, "hiring.applicationWithdrawnGymSuspended")).isEqualTo(1L);
        assertThat(told(invited, "invitation.withdrawnGymSuspended")).isEqualTo(1L);
        assertThat(told(hired, "hiring.applicationWithdrawnGymSuspended")).isZero();
        assertThat(told(declined, "invitation.withdrawnGymSuspended")).isZero();
    }

    @Test
    @DisplayName("a withdrawn invitation cannot be accepted, nor a withdrawn application reviewed — not even after reinstatement")
    void withdrawnIsFinal() {
        Long open = position("OPEN");
        Long applicant = fixtures.coach();
        Long app = application(open, applicant, "PENDING");
        Long invited = fixtures.coach();
        Long inv = invitation(invited, "PENDING");
        suspendGym();
        reinstateGym();

        assertThatThrownBy(() -> inTransaction(() -> gymInvitationService.respond(inv,
                new RespondInvitationRequest("ACCEPTED"))))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> inTransaction(() -> coachApplicationService.review(app,
                new ReviewApplicationRequest("ACCEPTED"))))
                .isInstanceOf(ConflictException.class);
        assertThat(status("gym_invitations", inv)).isEqualTo("WITHDRAWN");
        assertThat(status("coach_applications", app)).isEqualTo("WITHDRAWN");
        assertThat(status("gym_positions", open)).isEqualTo("CLOSED");
        assertThat(jdbc.queryForObject("SELECT affiliated_gym_id FROM coach_profiles WHERE id = ?",
                Long.class, applicant)).isNull();
    }

    // ── reinstatement ─────────────────────────────────────────────────────

    @Test
    @DisplayName("admin reinstates the gym: every affiliated coach is told in-person training is back; nobody else")
    void reinstatementTellsCoaches() {
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long elsewhere = fixtures.coach();
        suspendGym();
        assertThat(told(coach, "account.gymReinstatedInPersonResumed")).isZero();

        reinstateGym();

        assertThat(told(coach, "account.gymReinstatedInPersonResumed")).isEqualTo(1L);
        assertThat(told(elsewhere, "account.gymReinstatedInPersonResumed")).isZero();

        // Already active: setting it active again is not a reinstatement.
        reinstateGym();
        assertThat(told(coach, "account.gymReinstatedInPersonResumed")).isEqualTo(1L);
    }

    @Test
    @DisplayName("a timed suspension running out tells the coaches too")
    void expiryTellsCoaches() {
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        var reply = patch("/api/admin/users/" + manager() + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"it\",\"durationDays\":1}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        jdbc.update("UPDATE users SET suspended_until = now() - interval '1 minute' WHERE id = ?", manager());

        suspensionExpiryScheduler.reactivateExpiredSuspensions();

        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, manager()))
                .isEqualTo("ACTIVE");
        assertThat(told(coach, "account.gymReinstatedInPersonResumed")).isEqualTo(1L);
    }
}
