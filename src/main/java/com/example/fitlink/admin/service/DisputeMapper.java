package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.DisputeResponse;
import com.example.fitlink.admin.model.Dispute;

import java.math.BigDecimal;

/**
 * Dispute -> DisputeResponse, in one place.
 *
 * DisputeServiceImpl and DisputeController each carried their own copy of
 * this, which was survivable while a dispute had two possible sources and
 * stopped being so at four: the two copies had already drifted (one guarded
 * getStatus() for null, the other did not).
 *
 * Which names get filled in follows who the dispute is against, not which
 * table it points at: a session or a package is a coach's, so coach+client
 * are named; a class or a membership is a gym's, so client+gym are.
 */
public final class DisputeMapper {
    private DisputeMapper() {}

    /** For the routes that read disputes straight from the repository and have
     *  no payment service to hand — the client's own "my reports" list, which
     *  has no use for what the refund would be a percentage of. */
    public static DisputeResponse toResponse(Dispute d) {
        return toResponse(d, d.getPaidAmount());
    }

    public static DisputeResponse toResponse(Dispute d, BigDecimal amountPaid) {
        String coachName = null, clientName = null, gymName = null;
        if (d.getBooking() != null) {
            coachName  = d.getBooking().getCoach().getUser().getFullName();
            clientName = d.getBooking().getClient().getUser().getFullName();
        } else if (d.getClassRegistration() != null) {
            clientName = d.getClassRegistration().getClient().getUser().getFullName();
            gymName    = d.getClassRegistration().getClassSchedule().getGym().getBusinessName();
        } else if (d.getClientPackage() != null) {
            coachName  = d.getClientPackage().getCoach().getUser().getFullName();
            clientName = d.getClientPackage().getClient().getUser().getFullName();
        } else if (d.getClientMembership() != null) {
            clientName = d.getClientMembership().getClient().getUser().getFullName();
            gymName    = d.getClientMembership().getGym().getBusinessName();
        }
        return new DisputeResponse(
                d.getId(),
                d.getBooking() != null           ? d.getBooking().getId()           : null,
                d.getClassRegistration() != null ? d.getClassRegistration().getId() : null,
                d.getClientPackage() != null     ? d.getClientPackage().getId()     : null,
                d.getClientMembership() != null  ? d.getClientMembership().getId()  : null,
                d.getReason(),
                d.getStatus() != null ? d.getStatus().name() : null,
                d.getResolutionNotes(),
                d.getRefundIssued(),
                d.getRedeemed(),
                d.getResolvedAt() != null ? d.getResolvedAt().toString() : null,
                amountPaid,
                d.getRefundPercentage(),
                d.getRefundAmount(),
                coachName,
                clientName,
                gymName
        );
    }
}
