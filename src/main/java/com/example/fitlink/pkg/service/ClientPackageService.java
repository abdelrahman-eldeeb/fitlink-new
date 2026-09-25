package com.example.fitlink.pkg.service;

import com.example.fitlink.booking.model.Booking;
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
    /** Validates the package can fund a session with this specific coach, for
     *  the client who owns it — anyone else's package is "not found". */
    ClientPackage requireValidCredit(Long clientPackageId, Long clientProfileId,
                                     boolean sessionIsOnline, Long coachProfileId);

    /** US-21/US-16b — decrements sessionsRemaining; no-op for TIME_BASED packages. Called
     *  when a scanned session is completed ({@link #takeSessionForCompletedBooking}), when
     *  the coach completes a walk-in visit (PackageVisitService), when an admin marks an
     *  unscanned package booking a no-show (a forfeit), and when a coach chooses CONSUME on
     *  a late package cancellation. Never at booking time and never at a scan (phase_bs,
     *  owner brief 2026-09-25). */
    void consumeSessionIfApplicable(Long clientPackageId);

    /** A completed package booking takes its session: only a session-count package, only
     *  a booking whose QR was scanned (attended), and once per booking — the claim on
     *  bookings.package_session_used_at lets one caller win. True if a session was taken. */
    boolean takeSessionForCompletedBooking(Booking booking);

    /** Hands back the session this booking took, if it took one (package_session_used_at
     *  set). Capped at what was bought. False, and nothing changes, otherwise — a booking
     *  that is still live never took a session, it only reserved one. */
    boolean returnSessionIfTaken(Booking booking);

    /** Sessions spoken for but not yet taken: live bookings plus walk-in visits waiting
     *  for the coach. What is left to book or to scan is sessionsRemaining minus this. */
    long reservedSessions(Long clientPackageId);

    /** Refuses unless this package can be scanned for a visit right now: not rejected,
     *  coach assigned, unexpired, and — for a session-count package — a session left that
     *  no upcoming booking has reserved. A cash purchase still awaiting confirmation passes:
     *  its first scan is what confirms the cash. */
    ClientPackage requireScannable(Long clientPackageId);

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
