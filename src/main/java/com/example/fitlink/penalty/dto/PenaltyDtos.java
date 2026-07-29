package com.example.fitlink.penalty.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PenaltyDtos {
    private PenaltyDtos() {}

    public record PenaltyBalanceResponse(BigDecimal balance) {}

    public record PenaltyChargeResponse(
            Long id,
            Long bookingId,
            Long classRegistrationId,
            Long classScheduleId,
            String className,
            String coachName,
            String gymName,
            String payerType,
            BigDecimal amount,
            BigDecimal reversedAmount,
            Boolean paid,
            LocalDateTime createdAt,
            LocalDateTime paidAt
    ) {}
}
