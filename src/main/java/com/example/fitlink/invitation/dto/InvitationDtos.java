package com.example.fitlink.invitation.dto;

public final class InvitationDtos {
    private InvitationDtos() {}

    public record SendInvitationRequest(
            Long coachProfileId,
            Long positionId,      // nullable - can invite without a specific position
            String message
    ) {}

    public record InvitationResponse(
            Long id,
            Long gymId,
            String gymName,
            Long coachProfileId,
            String coachName,
            Long positionId,      // null for a general (not position-specific) invitation
            String positionTitle,
            String message,
            String contactEmail,
            String contactPhone,
            String status,
            String sentAt
    ) {}

    public record RespondInvitationRequest(String decision) {} // ACCEPTED or DECLINED
}
