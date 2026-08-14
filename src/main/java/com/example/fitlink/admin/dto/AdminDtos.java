package com.example.fitlink.admin.dto;

import java.math.BigDecimal;

public final class AdminDtos {
    private AdminDtos() {}

    public record RejectRequest(String reason) {}

    public record SetGymRevenueShareRequest(BigDecimal percentage) {}

    /** Exactly one of the four target ids is set — see ck_disputes_one_source.
     *  The package and membership ids are taken from the path, not the body,
     *  so on those two routes they may be left null here. */
    public record RaiseDisputeRequest(
            Long   bookingId,
            Long   classRegistrationId,
            Long   clientPackageId,
            Long   clientMembershipId,
            Long   raisedByUserId,
            String reason
    ) {}

    public record ResolveDisputeRequest(
            String  resolutionNotes,
            Boolean refundIssued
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
            // Denormalized so the admin UI can show who a dispute is between
            // instead of a raw id. coachName+clientName are set for a session
            // or package dispute; clientName+gymName for a class or membership
            // one — a package is a coach's product and a membership a gym's.
            String  coachName,
            String  clientName,
            String  gymName
    ) {}
}
