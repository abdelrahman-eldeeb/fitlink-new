package com.example.fitlink.reporting.dto;

import java.math.BigDecimal;
import java.util.List;

public final class ReportingDtos {
    private ReportingDtos() {}

    /** One point on a dashboard trend line — reuses the frontend's existing
     *  custom LineChart component (label/value pairs), same as HealthMetric. */
    public record TrendPoint(String label, BigDecimal amount) {}

    // ── US-29a — coach earnings ─────────────────────────────────────────────

    public record CoachEarningsResponse(
            BigDecimal sessionEarnings,
            BigDecimal packageEarnings,
            /** The coach's agreed share of the gym classes they were staffed
             *  onto. Zero for an independent coach, who runs none. */
            BigDecimal classEarnings,
            BigDecimal totalEarnings,
            Integer sessionCount,
            Integer packageCount,
            Integer classCount,
            List<TrendPoint> trend
    ) {}

    // ── US-29b — coach operational stats ────────────────────────────────────

    public record CoachOperationalStatsResponse(
            Integer totalBookings,
            Integer completedCount,
            Integer cancelledCount,
            Double cancellationRatePercent,
            Integer clientRosterSize,
            Integer activeClientCount
    ) {}

    // ── US-30a — gym revenue ─────────────────────────────────────────────────

    public record GymRevenueResponse(
            BigDecimal membershipRevenue,
            BigDecimal classRevenue,
            BigDecimal penaltyReceipts,
            BigDecimal coachRevenueShare,
            BigDecimal totalRevenue,
            List<TrendPoint> trend
    ) {}

    // ── US-30b — gym attendance & churn ─────────────────────────────────────

    public record PopularClassResponse(String className, Integer registrationCount) {}

    /**
     * The percentages are all derivable from the counts, and the counts are what
     * the gym screen actually shows — "3 of 4 turned up" says the same thing as
     * "75%" without asking the reader to hold a definition in their head.
     *
     * churnRatePercent and retentionRatePercent are exact complements of each
     * other (retention = 100 - churn); both are kept for any caller that wants
     * them, but showing both to a person is the same fact twice.
     */
    public record GymAttendanceChurnResponse(
            Double classAttendanceRatePercent,
            /** Registrants who were marked attended, for classes already held. */
            Integer classPlacesAttended,
            /** Those plus the ones who booked and never showed — the denominator. */
            Integer classPlacesBooked,
            List<PopularClassResponse> mostPopularClasses,
            Double churnRatePercent,
            Double retentionRatePercent,
            Integer membershipsExpiredInPeriod,
            Integer membershipsRenewedInPeriod
    ) {}

    // ── US-32a — admin platform metrics ─────────────────────────────────────

    public record AdminPlatformMetricsResponse(
            BigDecimal totalRevenue,
            Integer activeUserCount,
            Integer totalUserCount,
            Integer bookingVolume,
            Integer completedBookingVolume,
            Integer cancelledBookingVolume
    ) {}

    // ── US-32b — admin top performers ────────────────────────────────────────

    public record TopCoachResponse(
            Long coachProfileId, String fullName, BigDecimal revenue,
            BigDecimal averageRating, Integer ratingCount
    ) {}

    public record TopGymResponse(
            Long gymId, String businessName, BigDecimal revenue,
            BigDecimal averageRating, Integer ratingCount
    ) {}

    public record TopPerformersResponse(
            List<TopCoachResponse> topCoachesByRevenue,
            List<TopCoachResponse> topCoachesByRating,
            List<TopGymResponse> topGymsByRevenue,
            List<TopGymResponse> topGymsByRating
    ) {}
}
