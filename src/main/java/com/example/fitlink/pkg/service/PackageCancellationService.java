package com.example.fitlink.pkg.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.pkg.dto.PackageDtos.PackageCancellationDecisionResponse;

import java.util.List;

public interface PackageCancellationService {

    /** US-16b — no-op unless the booking is package-paid and being cancelled
     *  within the penalty window; creates a pending coach decision instead
     *  of Phase 3's automatic penalty charge. */
    void createPendingDecisionIfApplicable(Booking booking);

    List<PackageCancellationDecisionResponse> listPendingForCoach(Long coachProfileId);

    /** decision is "RETURN" or "CONSUME". */
    PackageCancellationDecisionResponse decide(Long decisionId, String decision);
}
