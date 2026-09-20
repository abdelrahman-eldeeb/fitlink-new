package com.example.fitlink.appeal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class AppealDtos {
    private AppealDtos() {}

    /** The longest appeal an account may write — the column's width. */
    public static final int MAX_APPEAL_LENGTH = 1000;

    public record SubmitAppealRequest(
            @NotBlank(message = "Say why the suspension should be reconsidered.")
            @Size(max = MAX_APPEAL_LENGTH, message = "An appeal can be at most 1,000 characters.")
            String text) {}

    /** decision is APPROVED (reinstate) or REJECTED; a rejection needs adminNotes — the reply the account reads. */
    public record RespondAppealRequest(
            String decision,
            @Size(max = 500, message = "A reply can be at most 500 characters.") String adminNotes) {}

    /**
     * One appeal, as the account that wrote it sees it — and as the admin's
     * history of earlier appeals shows it.
     *
     * @param text             what the account wrote
     * @param suspensionReason what it was appealing against, as recorded when it was sent
     * @param status           PENDING, APPROVED, REJECTED, or CLOSED (the suspension ended
     *                         some other way while it was open)
     * @param adminNotes       the admin's reply, when there is one
     */
    public record AppealResponse(
            Long id,
            String text,
            String suspensionReason,
            String status,
            String adminNotes,
            String submittedAt,
            String respondedAt
    ) {}

    /**
     * A row of the admin's queue: the appeal, the account and its suspension as
     * they stand now, and the account's earlier appeals, newest first.
     */
    public record AdminAppealResponse(
            Long id,
            Long userId,
            String userFullName,
            String userEmail,
            String role,
            String text,
            String suspensionReason,
            String suspendedAt,
            String suspendedUntil,
            boolean autoSuspended,
            String status,
            String submittedAt,
            List<AppealResponse> history
    ) {}
}
