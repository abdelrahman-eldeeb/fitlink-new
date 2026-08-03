package com.example.fitlink.pkg.service;

import com.example.fitlink.pkg.dto.PackageDtos.ClientPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageClientResponse;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.model.ClientPackage;

import java.util.List;

public interface ClientPackageService {

    /** US-16a — simulated payment, same convention as booking/class checkout. */
    ClientPackageResponse purchase(PurchasePackageRequest request);

    List<ClientPackageResponse> listForClient(Long clientProfileId);

    /** Booking-time check only — does NOT decrement. Throws ConflictException if invalid/
     *  expired/out of sessions, or if the package's online/in-person scope doesn't match
     *  the session being booked. */
    /** Validates the package can fund a session with this specific coach. */
    ClientPackage requireValidCredit(Long clientPackageId, boolean sessionIsOnline, Long coachProfileId);

    /** US-21/US-16b — decrements sessionsRemaining; no-op for TIME_BASED packages. Called at
     *  completion time (normal flow) or when a coach chooses CONSUME on a late package
     *  cancellation — never at booking time, since booking only reserves. */
    void consumeSessionIfApplicable(Long clientPackageId);

    /** "Random coach" gym-use packages awaiting the gym's assignment. */
    List<ClientPackageResponse> listPendingAssignmentsForGym(Long gymId);

    /** Gym assigns (or reassigns) which coach's package a "Random" purchase resolves to. */
    ClientPackageResponse assignCoach(Long clientPackageId, Long newCoachPackageId);

    /** Coach-facing — every client currently holding one of this coach's packages. */
    List<CoachPackageClientResponse> listForCoach(Long coachProfileId);

    /** Cash package purchases awaiting confirmation that the money arrived. */
    List<ClientPackageResponse> listPendingPaymentsForCoach(Long coachProfileId);

    List<ClientPackageResponse> listPendingPaymentsForGym(Long gymId);

    /** Coach/gym confirms the cash was handed over — activates the package. */
    ClientPackageResponse confirmPayment(Long clientPackageId);

    /** Coach/gym says the money never arrived — the purchase is voided. */
    ClientPackageResponse rejectPayment(Long clientPackageId);

    /** Auto-rejects cash purchases nobody confirmed within afterDays.
     *  Returns how many were swept. */
    int sweepStalePendingPayments(int afterDays);

    /** US-57b — true if this client currently holds a non-expired, credit-remaining
     *  package with this coach ("packaged client" gate for coach annotations). */
    boolean hasActivePackageWithCoach(Long clientId, Long coachId);

    /** True if the client holds a usable package with ANY coach — used to keep
     *  already-committed clients out of coach browse results. */
    boolean hasAnyActivePackage(Long clientId);

    /** One live purchase per gym — an active package with any of that gym's
     *  coaches, or an unexpired membership there. */
    boolean hasActivePurchaseAtGym(Long clientId, Long gymId);
}
