package com.example.fitlink.common.util;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.user.model.CoachProfile;

/**
 * Nothing a client can see comes from an unapproved account.
 *
 * Coach and gym search already filter on APPROVED, so a pending or rejected
 * account never turns up there — but that only hid the account, not the things
 * it made. A rejected gym could still schedule classes, and those classes went
 * straight into the client's browse feed, which queries schedules rather than
 * gyms. Search filtering alone was never going to hold: every list that reaches
 * a client would have to remember to join back to the owner.
 *
 * So the gate goes on creation, where there is one call site per kind of thing,
 * and the browse feed filters as well — an account can be rejected after it has
 * already published, and that has to take its work down with it.
 *
 * PENDING is refused alongside REJECTED. An account waiting on review hasn't
 * been turned down, but it hasn't been let in either, and a client booking
 * against it would be booking with someone the platform hasn't vetted.
 */
public final class ApprovalGate {

    private ApprovalGate() {}

    public static void requireApproved(Gym gym, String action) {
        if (gym.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new ConflictException(message("gym", gym.getApprovalStatus(), action));
        }
    }

    public static void requireApproved(CoachProfile coach, String action) {
        if (coach.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new ConflictException(message("account", coach.getApprovalStatus(), action));
        }
    }

    /**
     * The other side of the same rule: nobody can book, buy from or assign a
     * coach FitLink has not approved. Sign-up is open (owner, 2026-09-18), so
     * a pending coach exists in the system from the first minute — this is what
     * keeps them out of every path that sells them, not only the ones that
     * start from the coach's own screens.
     */
    public static void requireSellable(CoachProfile coach) {
        if (coach.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new ConflictException("This coach hasn't been approved by FitLink yet, "
                    + "so they can't be booked or assigned.");
        }
        // Approved but suspended sells nothing either (owner rule 2026-09-18).
        SuspensionGate.requireSellable(coach);
    }

    private static String message(String subject, ApprovalStatus status, String action) {
        return status == ApprovalStatus.REJECTED
                ? "Your " + subject + " was rejected, so you can't " + action
                  + ". Contact support if you think this is a mistake."
                : "Your " + subject + " is still awaiting admin approval, so you can't "
                  + action + " yet.";
    }
}
