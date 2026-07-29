package com.example.fitlink.appeal.dto;

public final class AppealDtos {
    private AppealDtos() {}

    public record SubmitAppealRequest(String reason) {}

    public record RespondAppealRequest(String decision, String adminNotes) {} // APPROVED or REJECTED

    public record AppealResponse(
            Long id,
            Long userId,
            String userFullName,
            String userEmail,
            String reason,
            String status,
            String adminNotes,
            String submittedAt,
            String respondedAt
    ) {}
}
