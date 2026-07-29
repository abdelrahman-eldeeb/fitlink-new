package com.example.fitlink.penalty.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PenaltyAppealDtos {
    private PenaltyAppealDtos() {}

    public record SubmitPenaltyAppealRequest(Long userId, String reason, String evidence) {}

    /** decision: APPROVED or REJECTED. reversalAmount is optional — null means
     *  "reverse the full remaining amount still owed on the charge". */
    public record RespondPenaltyAppealRequest(String decision, String adminNotes, BigDecimal reversalAmount) {}

    public record PenaltyAppealResponse(
            Long id,
            Long penaltyChargeId,
            BigDecimal chargeAmount,
            BigDecimal chargeReversedAmount,
            String payerType,
            String className,
            Long bookingId,
            Long submittedByUserId,
            String submittedByName,
            String reason,
            String evidence,
            String status,
            String adminNotes,
            BigDecimal reversedAmount,
            LocalDateTime submittedAt,
            LocalDateTime respondedAt
    ) {}
}
