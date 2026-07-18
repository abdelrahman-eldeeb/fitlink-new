package com.example.fitlink.admin.dto;

import java.math.BigDecimal;

public final class AdminDtos {
    private AdminDtos() {}

    public record RejectRequest(String reason) {}

    public record SetGymRevenueShareRequest(BigDecimal percentage) {}

    public record RaiseDisputeRequest(
            Long   bookingId,            // null for class disputes
            Long   classRegistrationId,  // null for booking disputes
            Long   raisedByUserId,
            String reason
    ) {}

    public record ResolveDisputeRequest(
            String  resolutionNotes,
            Boolean refundIssued
    ) {}

    public record DisputeResponse(
            Long    id,
            Long    bookingId,            // null for class disputes
            Long    classRegistrationId,  // null for booking disputes
            String  reason,
            String  status,
            String  resolutionNotes,
            Boolean refundIssued,
            Boolean redeemed,
            String  resolvedAt
    ) {}
}
