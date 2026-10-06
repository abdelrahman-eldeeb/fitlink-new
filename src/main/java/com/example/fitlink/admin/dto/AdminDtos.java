package com.example.fitlink.admin.dto;

import java.math.BigDecimal;

public final class AdminDtos {
    private AdminDtos() {}

    public record RejectRequest(String reason) {}

    /** GET /api/admin/coaches/{id}/national-id — the one place the number is
     *  ever read back. Null for a coach who signed up before it was asked for. */
    public record CoachNationalIdResponse(Long coachProfileId, String nationalId) {}

    public record SetGymRevenueShareRequest(BigDecimal percentage) {}

    /** Exactly one of the four target ids is set — see ck_disputes_one_source.
     *  The package and membership ids are taken from the path, not the body,
     *  so on those two routes they may be left null here. */
    public record RaiseDisputeRequest(
            Long   bookingId,
            Long   classRegistrationId,
            Long   clientPackageId,
            Long   clientMembershipId,
            String reason
    ) {}

    /** {@code refundPercentage} is how much of what the client paid to give
     *  back, 0 < p <= 100 — a partly-valid complaint can be settled at 40%
     *  instead of all or nothing. Ignored when {@code refundIssued} is false,
     *  and defaults to a full 100% when a refund is granted without one. */
    public record ResolveDisputeRequest(
            String     resolutionNotes,
            Boolean    refundIssued,
            BigDecimal refundPercentage
    ) {}

    public record DisputeResponse(
            Long    id,
            // Exactly one of these four is set; it is also what tells the admin
            // queue which kind of dispute it is looking at.
            Long    bookingId,
            Long    classRegistrationId,
            Long    clientPackageId,
            Long    clientMembershipId,
            String  reason,
            String  status,
            String  resolutionNotes,
            Boolean refundIssued,
            Boolean redeemed,
            String  resolvedAt,
            // What the client actually handed over, so the admin queue can show
            // "paid EGP 500" next to the percentage box rather than asking the
            // admin to guess what they are taking a percentage of. Null on the
            // routes that read disputes straight from the repository — only the
            // client's own "my reports" list, which has no use for it.
            BigDecimal amountPaid,
            // Both null until an admin grants a refund.
            BigDecimal refundPercentage,
            BigDecimal refundAmount,
            // Denormalized so the admin UI can show who a dispute is between
            // instead of a raw id. coachName+clientName are set for a session
            // or package dispute; clientName+gymName for a class or membership
            // one — a package is a coach's product and a membership a gym's.
            String  coachName,
            String  clientName,
            String  gymName
    ) {}
}
