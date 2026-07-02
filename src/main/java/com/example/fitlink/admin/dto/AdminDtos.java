package com.example.fitlink.admin.dto;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class AdminDtos {

    private AdminDtos() {
    }

    /** US-10a-adjacent — admin records the agreed gym/coach revenue split per coach. */
    public record SetGymRevenueShareRequest(
            java.math.BigDecimal percentage
    ) {
    }

    /** US-10a — admin rejects a pending coach or gym with a stated reason. */
    public record RejectRequest(
            String reason
    ) {
    }

    /** US-10c — either party flags a booking for admin review. */
    public record RaiseDisputeRequest(
            Long bookingId,
            Long raisedByUserId,
            String reason
    ) {
    }

    public record ResolveDisputeRequest(
            String resolutionNotes,
            Boolean refundIssued
    ) {
    }

    public record DisputeResponse(
            Long id,
            Long bookingId,
            String reason,
            String status,
            String resolutionNotes,
            Boolean refundIssued,
            /** Non-null once resolved. Client polls GET /api/disputes/booking/{bookingId}
             *  to check for resolution - when resolvedAt is present, they know. */
            String resolvedAt
    ) {
    }
}
