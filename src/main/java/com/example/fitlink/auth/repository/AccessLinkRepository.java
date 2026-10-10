package com.example.fitlink.auth.repository;

import com.example.fitlink.booking.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * Answers the two questions OwnershipGuard cannot read off a URL.
 *
 * <h2>"Does this provider have any business with this client?"</h2>
 * Coaches and gyms genuinely need client data — a coach writes diet plans, a gym
 * checks a membership — so they cannot simply be locked out of
 * {@code /api/clients/{id}/…}. But letting <em>any</em> coach read
 * <em>any</em> client would be barely better than no authorisation at all: one
 * compromised coach account would read every client's health notes. Access is
 * therefore granted by relationship, not by role.
 *
 * <h2>"Is this record one of mine?"</h2>
 * A path like {@code /api/bookings/847} names a record without saying whose, so
 * the record has to be loaded and its parties compared. Every such check is
 * written the same way: one query that counts the row only if the given user is
 * one of the people it concerns, so a "no" is indistinguishable from "no such
 * record" — which is what stops ids being probed.
 *
 * <h2>Why every join is a LEFT JOIN</h2>
 * Not stylistic. A booking can be waiting for a gym to assign a coach; a coach
 * can be independent with no gym; a class can run without a named coach. An
 * inner join silently drops those rows, and the count comes back zero even for
 * the client who owns the record — locking people out of their own data. Every
 * path through these queries has to survive its optional halves being null.
 *
 * <p>Bound to Booking only because Spring Data needs a root entity; the queries
 * reach wherever the link actually is.
 */
public interface AccessLinkRepository extends JpaRepository<Booking, Long> {

    // ── provider ↔ client relationships ─────────────────────────────────────
    //
    // Each of these answers for a set of clients at once, so a list that says
    // row by row whether its client link will open asks once per page, not
    // once per row (OwnershipGuard.reachableClients). A single check is a set
    // of one.

    /**
     * A session this coach has actually run for this client (FL-17, owner
     * decision 2026-09-18). Upcoming and cancelled bookings do not count: a
     * booking made and cancelled a minute later used to open the client's
     * health notes to that coach for good. What a coach needs to prepare an
     * upcoming session is reached through the booking itself instead — see
     * {@link #bookingHealthNotesReadableBy}.
     */
    @Query("""
            SELECT DISTINCT b.client.id FROM Booking b
            WHERE b.client.id IN :clientProfileIds AND b.coach.user.id = :coachUserId
              AND b.status = com.example.fitlink.booking.model.BookingStatus.COMPLETED
            """)
    List<Long> clientsWithCompletedBookings(@Param("coachUserId") Long coachUserId,
                                            @Param("clientProfileIds") Collection<Long> clientProfileIds);

    /** A package the client bought from this coach. Separate from bookings
     *  because a package can be bought before any session is booked, and the
     *  coach needs the client's details to plan it. Only a real purchase: a
     *  cash sale the coach turned down, or one refunded in full, is no
     *  relationship (owner, 2026-09-18 — nothing cancelled counts). */
    @Query("""
            SELECT DISTINCT p.client.id FROM ClientPackage p
            WHERE p.client.id IN :clientProfileIds AND p.coach.user.id = :coachUserId
              AND p.paymentConfirmationStatus <> com.example.fitlink.common.model.PaymentConfirmationStatus.REJECTED
              AND NOT EXISTS (SELECT d FROM Dispute d WHERE d.clientPackage = p
                               AND d.refundIssued = true AND d.refundAmount >= p.pricePaid)
            """)
    List<Long> clientsWithPackages(@Param("coachUserId") Long coachUserId,
                                   @Param("clientProfileIds") Collection<Long> clientProfileIds);

    /**
     * A session with this coach still ahead (phase_cg, My Health): CONFIRMED,
     * paid, and not yet over. Package sessions are bookings too, so they count
     * here as well. Ends when the session ends.
     */
    @Query("""
            SELECT DISTINCT b.client.id FROM Booking b
            WHERE b.client.id IN :clientProfileIds AND b.coach.user.id = :coachUserId
              AND b.status = com.example.fitlink.booking.model.BookingStatus.CONFIRMED
              AND b.paymentConfirmationStatus = com.example.fitlink.common.model.PaymentConfirmationStatus.CONFIRMED
              AND b.coachAssignmentPending = false
              AND b.scheduledEnd > :now
            """)
    List<Long> clientsWithUpcomingSessions(@Param("coachUserId") Long coachUserId,
                                           @Param("clientProfileIds") Collection<Long> clientProfileIds,
                                           @Param("now") java.time.LocalDateTime now);

    /**
     * A live package with this coach (phase_cg, My Health) — the liveness
     * PackageMessagingService.closedReason applies: paid, a coach assigned and
     * it is this one, not past its end, sessions left; and, as everywhere,
     * not refunded in full.
     */
    @Query("""
            SELECT DISTINCT p.client.id FROM ClientPackage p
            WHERE p.client.id IN :clientProfileIds AND p.coach.user.id = :coachUserId
              AND p.paymentConfirmationStatus = com.example.fitlink.common.model.PaymentConfirmationStatus.CONFIRMED
              AND p.coachAssignmentPending = false
              AND (p.expiresAt IS NULL OR p.expiresAt > :now)
              AND (p.sessionsRemaining IS NULL OR p.sessionsRemaining > 0)
              AND NOT EXISTS (SELECT d FROM Dispute d WHERE d.clientPackage = p
                               AND d.refundIssued = true AND d.refundAmount >= p.pricePaid)
            """)
    List<Long> clientsWithLivePackages(@Param("coachUserId") Long coachUserId,
                                       @Param("clientProfileIds") Collection<Long> clientProfileIds,
                                       @Param("now") java.time.LocalDateTime now);

    /**
     * A place in a class this coach teaches — the class's coach as it stands
     * now, so a class reassigned or unassigned stops counting at once (owner,
     * 2026-09-19). REGISTERED counts as well as ATTENDED: the coach prepares
     * for the people in front of them, as they do with a package. A cancelled
     * place, or a FULL attempt that never was one, counts for nothing.
     *
     * <p>Only until the class ends — class_date + end_time, compared with
     * {@code today}/{@code timeNow} in the deployment's zone (owner, same
     * day). After that the class counts for nothing, ATTENDED included; a
     * completed session or a package is what lasts. And what it gives is
     * read-only — {@link com.example.fitlink.auth.web.OwnershipGuard} never
     * counts it for a write.
     */
    @Query("""
            SELECT DISTINCT r.client.id FROM ClassRegistration r
            WHERE r.client.id IN :clientProfileIds
              AND r.classSchedule.coachProfile.user.id = :coachUserId
              AND r.status IN (com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED,
                               com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED)
              AND (r.classSchedule.classDate > :today
                   OR (r.classSchedule.classDate = :today AND r.classSchedule.endTime > :timeNow))
            """)
    List<Long> clientsInClassesTaught(@Param("coachUserId") Long coachUserId,
                                      @Param("clientProfileIds") Collection<Long> clientProfileIds,
                                      @Param("today") java.time.LocalDate today,
                                      @Param("timeNow") java.time.LocalTime timeNow);

    /**
     * Whether this client has actually bought something from this coach — a
     * session or a class place that was not cancelled, or a package. It is what
     * unlocks the client's phone number in the coach's client directory (owner,
     * 2026-09-18). Deliberately wider than {@link #clientsWithCompletedBookings}:
     * an upcoming booking is already a purchase.
     *
     * <p>A class place counts only until the class ends (owner, 2026-09-19),
     * compared as in {@link #clientsInClassesTaught}: after that a class-only
     * coach sees no number. Sessions and packages are unchanged, and so is the
     * gym's {@link #purchasesAtGym}.
     */
    @Query("""
            SELECT (SELECT COUNT(b) FROM Booking b
                     WHERE b.client.id = :clientProfileId AND b.coach.user.id = :coachUserId
                       AND b.status <> com.example.fitlink.booking.model.BookingStatus.CANCELLED)
                 + (SELECT COUNT(p) FROM ClientPackage p
                     WHERE p.client.id = :clientProfileId AND p.coach.user.id = :coachUserId
                       AND p.paymentConfirmationStatus <> com.example.fitlink.common.model.PaymentConfirmationStatus.REJECTED
                       AND NOT EXISTS (SELECT d FROM Dispute d WHERE d.clientPackage = p
                                        AND d.refundIssued = true AND d.refundAmount >= p.pricePaid))
                 + (SELECT COUNT(r) FROM ClassRegistration r
                     WHERE r.client.id = :clientProfileId
                       AND r.classSchedule.coachProfile.user.id = :coachUserId
                       AND r.status IN (com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED,
                                        com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED)
                       AND (r.classSchedule.classDate > :today
                            OR (r.classSchedule.classDate = :today AND r.classSchedule.endTime > :timeNow)))
            FROM CoachProfile c WHERE c.user.id = :coachUserId
            """)
    Long purchasesFromCoach(@Param("coachUserId") Long coachUserId,
                            @Param("clientProfileId") Long clientProfileId,
                            @Param("today") java.time.LocalDate today,
                            @Param("timeNow") java.time.LocalTime timeNow);

    /**
     * A membership at a gym this person manages, while it is a real purchase —
     * not a cash sale the gym turned down, not one refunded in full through a
     * dispute. Like a package: bought is enough, used or not.
     */
    @Query("""
            SELECT DISTINCT m.client.id FROM ClientMembership m
            WHERE m.client.id IN :clientProfileIds AND m.gym.manager.id = :managerUserId
              AND m.paymentConfirmationStatus <> com.example.fitlink.common.model.PaymentConfirmationStatus.REJECTED
              AND NOT EXISTS (SELECT d FROM Dispute d WHERE d.clientMembership = m
                               AND d.refundIssued = true AND d.refundAmount >= m.pricePaid)
            """)
    List<Long> clientsWithMembershipsAtGym(@Param("managerUserId") Long managerUserId,
                                           @Param("clientProfileIds") Collection<Long> clientProfileIds);

    /** A place in one of this gym's classes that the client actually attended
     *  — the class counterpart of {@link #clientsWithCompletedBookingsAtGym} (owner,
     *  2026-09-18). A place still to come shows the phone on the roster row
     *  only; a cancelled one counts for nothing. */
    @Query("""
            SELECT DISTINCT r.client.id FROM ClassRegistration r
            WHERE r.client.id IN :clientProfileIds
              AND r.classSchedule.gym.manager.id = :managerUserId
              AND r.status = com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED
            """)
    List<Long> clientsWithAttendedClassesAtGym(@Param("managerUserId") Long managerUserId,
                                               @Param("clientProfileIds") Collection<Long> clientProfileIds);

    /** A session one of this gym's affiliated coaches has run — the gym desk
     *  settles those, so the gym stands where the coach does: the same
     *  completed-only rule as {@link #clientsWithCompletedBookings} (owner,
     *  2026-09-18). */
    @Query("""
            SELECT DISTINCT b.client.id FROM Booking b
            WHERE b.client.id IN :clientProfileIds
              AND b.coach.affiliatedGym.manager.id = :managerUserId
              AND b.status = com.example.fitlink.booking.model.BookingStatus.COMPLETED
            """)
    List<Long> clientsWithCompletedBookingsAtGym(@Param("managerUserId") Long managerUserId,
                                                 @Param("clientProfileIds") Collection<Long> clientProfileIds);

    /**
     * Whether this client has bought something at this gym — a session with
     * one of its coaches or a class place, either still on or already done,
     * or a real membership. The gym's version of {@link #purchasesFromCoach}:
     * it unlocks the phone number in the client directory, and a purchase that
     * was cancelled takes it away again.
     */
    @Query("""
            SELECT (SELECT COUNT(b) FROM Booking b
                     WHERE b.client.id = :clientProfileId
                       AND b.coach.affiliatedGym.manager.id = :managerUserId
                       AND b.status <> com.example.fitlink.booking.model.BookingStatus.CANCELLED)
                 + (SELECT COUNT(r) FROM ClassRegistration r
                     WHERE r.client.id = :clientProfileId
                       AND r.classSchedule.gym.manager.id = :managerUserId
                       AND r.status IN (com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED,
                                        com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED))
                 + (SELECT COUNT(m) FROM ClientMembership m
                     WHERE m.client.id = :clientProfileId AND m.gym.manager.id = :managerUserId
                       AND m.paymentConfirmationStatus <> com.example.fitlink.common.model.PaymentConfirmationStatus.REJECTED
                       AND NOT EXISTS (SELECT d FROM Dispute d WHERE d.clientMembership = m
                                        AND d.refundIssued = true AND d.refundAmount >= m.pricePaid))
            FROM User u WHERE u.id = :managerUserId
            """)
    Long purchasesAtGym(@Param("managerUserId") Long managerUserId,
                        @Param("clientProfileId") Long clientProfileId);

    // ── "is this record one of mine?" ───────────────────────────────────────

    /** Client, coach, or the manager of the coach's gym — the gym settles cash
     *  and assigns coaches for its affiliated staff, so it has a real claim. */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            LEFT JOIN b.client client       LEFT JOIN client.user clientUser
            LEFT JOIN b.coach coach         LEFT JOIN coach.user coachUser
            LEFT JOIN coach.affiliatedGym gym LEFT JOIN gym.manager manager
            WHERE b.id = :id AND (clientUser.id = :userId
                               OR coachUser.id = :userId
                               OR manager.id = :userId)
            """)
    long bookingVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * Whether this user is the coach of this booking, and it is not cancelled —
     * the one thing that lets a coach read the client's health notes before a
     * first session has been run (FL-17). Deliberately narrower than
     * {@link #bookingVisibleTo}: the gym settles the booking's cash, which is no
     * reason for it to read the client's medical history, and the client has
     * their own endpoint for their own notes.
     */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.id = :bookingId AND b.coach.user.id = :coachUserId
              AND b.status <> com.example.fitlink.booking.model.BookingStatus.CANCELLED
            """)
    long bookingHealthNotesReadableBy(@Param("bookingId") Long bookingId,
                                      @Param("coachUserId") Long coachUserId);

    /** Client, the class's coach, or the gym running it. Gym-led, so the gym
     *  comes off the schedule rather than off the coach's affiliation. */
    @Query("""
            SELECT COUNT(r) FROM ClassRegistration r
            LEFT JOIN r.client client            LEFT JOIN client.user clientUser
            LEFT JOIN r.classSchedule schedule
            LEFT JOIN schedule.coachProfile coach LEFT JOIN coach.user coachUser
            LEFT JOIN schedule.gym gym            LEFT JOIN gym.manager manager
            WHERE r.id = :id AND (clientUser.id = :userId
                               OR coachUser.id = :userId
                               OR manager.id = :userId)
            """)
    long classRegistrationVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /** Client, the coach who sold it, or that coach's gym (it confirms cash
     *  package payments). */
    @Query("""
            SELECT COUNT(p) FROM ClientPackage p
            LEFT JOIN p.client client         LEFT JOIN client.user clientUser
            LEFT JOIN p.coach coach           LEFT JOIN coach.user coachUser
            LEFT JOIN coach.affiliatedGym gym LEFT JOIN gym.manager manager
            WHERE p.id = :id AND (clientUser.id = :userId
                               OR coachUser.id = :userId
                               OR manager.id = :userId)
            """)
    long clientPackageVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /** A package conversation: its client or its coach, and nobody else — not
     *  the coach's gym, which can see the package but is not in the
     *  conversation. The coach is the conversation's own, so a coach a package
     *  was reassigned away from keeps their history and the new one does not
     *  inherit it. */
    @Query("""
            SELECT COUNT(c) FROM PackageConversation c
            JOIN c.coach coach JOIN coach.user coachUser
            JOIN c.client client JOIN client.user clientUser
            WHERE c.id = :id AND (clientUser.id = :userId OR coachUser.id = :userId)
            """)
    long conversationVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /** Client, or the gym that sold the membership. No coach is involved — a
     *  membership is the gym's product start to finish. */
    @Query("""
            SELECT COUNT(m) FROM ClientMembership m
            LEFT JOIN m.client client LEFT JOIN client.user clientUser
            LEFT JOIN m.gym gym       LEFT JOIN gym.manager manager
            WHERE m.id = :id AND (clientUser.id = :userId OR manager.id = :userId)
            """)
    long clientMembershipVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * Whoever raised the dispute, or the provider it is against.
     *
     * <p>Long because a dispute hangs off exactly one of four sources and the
     * provider is a different entity in each: a booking's coach, a class's gym,
     * a package's coach, a membership's gym. Three of the four branches are
     * null on any given row, which is precisely why none of these joins can be
     * an inner one.
     *
     * <p>Resolving a dispute is a separate matter — that is admin-only and
     * enforced by route rule, not here.
     */
    @Query("""
            SELECT COUNT(d) FROM Dispute d
            LEFT JOIN d.raisedBy raiser
            LEFT JOIN d.booking booking
            LEFT JOIN booking.coach bookingCoach       LEFT JOIN bookingCoach.user bookingCoachUser
            LEFT JOIN d.classRegistration registration
            LEFT JOIN registration.classSchedule schedule
            LEFT JOIN schedule.gym classGym            LEFT JOIN classGym.manager classGymManager
            LEFT JOIN d.clientPackage pkg
            LEFT JOIN pkg.coach packageCoach           LEFT JOIN packageCoach.user packageCoachUser
            LEFT JOIN d.clientMembership membership
            LEFT JOIN membership.gym membershipGym     LEFT JOIN membershipGym.manager membershipGymManager
            WHERE d.id = :id AND (raiser.id = :userId
                               OR bookingCoachUser.id = :userId
                               OR classGymManager.id = :userId
                               OR packageCoachUser.id = :userId
                               OR membershipGymManager.id = :userId)
            """)
    long disputeVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    // ── the long tail: records named without an owner in the path ───────────
    //
    // Everything above answers "may this person see this record". The block
    // below is a mix of that and something stricter. Endpoints like
    // /api/invitations/{id}/respond carry no owner id at all, so this guard is
    // the only authorisation they will ever get — a "can see" test there would
    // let the gym answer its own invitation. Those are named *By rather than
    // *VisibleTo, and they name the single party entitled to act.

    /**
     * The gym running the class, the coach assigned to it, or a client with a
     * place in it.
     *
     * <p>Browsing a class is open to anyone signed in and is allowlisted in the
     * guard, not here — this is the test for its roster and its writes.
     * {@code coachProfile} is nullable while a class waits for an assignment,
     * which is why its join cannot be an inner one.
     */
    @Query("""
            SELECT COUNT(s) FROM ClassSchedule s
            LEFT JOIN s.gym gym                   LEFT JOIN gym.manager manager
            LEFT JOIN s.coachProfile coach        LEFT JOIN coach.user coachUser
            WHERE s.id = :id AND (manager.id = :userId
                               OR coachUser.id = :userId
                               OR EXISTS (SELECT 1 FROM ClassRegistration r
                                          WHERE r.classSchedule = s
                                            AND r.client.user.id = :userId))
            """)
    long classScheduleVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * The gym running the class, or the coach assigned to it — the staff, and
     * not the people registered.
     *
     * <p>Separate from {@link #classScheduleVisibleTo} because being in a class
     * is not the same as running one. A registrant passes the visibility test,
     * and must: they cancel their own place and confirm their own attendance
     * through it. They have no business setting the class's capacity or reading
     * the roster, which is every other attendee's name and id.
     */
    @Query("""
            SELECT COUNT(s) FROM ClassSchedule s
            LEFT JOIN s.gym gym            LEFT JOIN gym.manager manager
            LEFT JOIN s.coachProfile coach LEFT JOIN coach.user coachUser
            WHERE s.id = :id AND (manager.id = :userId OR coachUser.id = :userId)
            """)
    long classScheduleStaffedBy(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * The coach who sells it, or the gym they are affiliated with.
     *
     * <p>This used to say the gym "takes a cut of it but does not edit it",
     * which was never true of the code beside it:
     * {@code POST /api/gyms/{gymId}/coaches/{coachProfileId}/packages} exists
     * precisely so a gym can place an in-person package on an affiliated
     * coach's behalf, and its Packages screen has the form. A gym that can
     * create one and never retire it is the worse of the two readings.
     *
     * <p>Not an online one: online packages are the coach's own business, the
     * gym neither places nor retires them (owner, 2026-10-03).
     */
    @Query("""
            SELECT COUNT(p) FROM CoachPackage p
            LEFT JOIN p.coach coach LEFT JOIN coach.user coachUser
            LEFT JOIN coach.affiliatedGym gym LEFT JOIN gym.manager manager
            WHERE p.id = :id AND (coachUser.id = :userId
                OR (manager.id = :userId
                    AND p.deliveryMode <> com.example.fitlink.pkg.model.PackageDelivery.ONLINE))
            """)
    long coachPackageOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    /** The gym that offers the tier. */
    @Query("""
            SELECT COUNT(t) FROM MembershipTier t
            LEFT JOIN t.gym gym LEFT JOIN gym.manager manager
            WHERE t.id = :id AND manager.id = :userId
            """)
    long membershipTierOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    /** The gym that posted the vacancy. Applying to one is open to any coach
     *  and is allowlisted in the guard. */
    @Query("""
            SELECT COUNT(p) FROM GymPosition p
            LEFT JOIN p.gym gym LEFT JOIN gym.manager manager
            WHERE p.id = :id AND manager.id = :userId
            """)
    long gymPositionOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    /** The gym whose position was applied to — deliberately not the applicant.
     *  This backs {@code /api/applications/{id}/review}, and a coach who could
     *  reach it would be accepting themselves. */
    @Query("""
            SELECT COUNT(a) FROM CoachApplication a
            LEFT JOIN a.gymPosition position LEFT JOIN position.gym gym
            LEFT JOIN gym.manager manager
            WHERE a.id = :id AND manager.id = :userId
            """)
    long applicationReviewableBy(@Param("id") Long id, @Param("userId") Long userId);

    /** The invited coach. The gym sent it; answering it is the coach's. */
    @Query("""
            SELECT COUNT(i) FROM GymInvitation i
            LEFT JOIN i.coach coach LEFT JOIN coach.user coachUser
            WHERE i.id = :id AND coachUser.id = :userId
            """)
    long invitationAnswerableBy(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * The client it was sent to. The coach wrote it; replying is the client's.
     *
     * <p>The exact mirror of {@code invitationAnswerableBy} above, and it used
     * to name the wrong party. {@code CoachInquiry} is documented as "a coach
     * reaching out to a prospective client (mirrors GymInvitation, but coach →
     * client)", the service notifies the <em>client</em> to "open Inquiries
     * from your profile to reply", and the client is the one who may block
     * them. Admitting the coach here let the sender answer their own message —
     * and, with the route rule that matched it, meant the client could not.
     */
    @Query("""
            SELECT COUNT(i) FROM CoachInquiry i
            LEFT JOIN i.client client LEFT JOIN client.user clientUser
            WHERE i.id = :id AND clientUser.id = :userId
            """)
    long inquiryAnswerableBy(@Param("id") Long id, @Param("userId") Long userId);

    /** The coach. The client requests the cancellation; the coach decides it,
     *  so the client must not reach the deciding endpoint. */
    @Query("""
            SELECT COUNT(d) FROM PackageCancellationDecision d
            LEFT JOIN d.coach coach LEFT JOIN coach.user coachUser
            WHERE d.id = :id AND coachUser.id = :userId
            """)
    long packageCancellationDecidableBy(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * Whether this coach is affiliated with the gym the caller manages.
     *
     * <p>The relationship {@code OwnershipGuard.ownsCoachProfile} cannot see.
     * That method compares identities, which is right for a coach's own data
     * and wrong for the handful of routes the employing gym operates — its
     * timetable, its cash, its packages. Kept as one query so "affiliated" has
     * a single definition, and used only where a route says the gym belongs.
     */
    @Query("""
            SELECT COUNT(c) FROM CoachProfile c
            LEFT JOIN c.affiliatedGym gym LEFT JOIN gym.manager manager
            WHERE c.id = :id AND manager.id = :userId
            """)
    long coachAffiliatedWithManager(@Param("id") Long id, @Param("userId") Long userId);

    /** The coach whose calendar it is, or the gym that runs it — the gym's
     *  Sessions tab retimes and cancels an affiliated coach's in-person slots.
     *  Online slots are the coach's alone (owner, 2026-10-03). */
    @Query("""
            SELECT COUNT(s) FROM AvailabilitySlot s
            LEFT JOIN s.coach coach LEFT JOIN coach.user coachUser
            LEFT JOIN coach.affiliatedGym gym LEFT JOIN gym.manager manager
            WHERE s.id = :id AND (coachUser.id = :userId
                OR (manager.id = :userId
                    AND s.deliveryMode <> com.example.fitlink.workinghours.model.DeliveryMode.ONLINE))
            """)
    long availabilitySlotOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    /** The addressee. {@code userId} is a plain column here, not a relation,
     *  so there is nothing to join. */
    @Query("SELECT COUNT(n) FROM Notification n WHERE n.id = :id AND n.userId = :userId")
    long notificationOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    // ── nutrition and workout: client's record, coach's work ────────────────
    //
    // These all sit under an owner that the guard already pins
    // (/api/clients/{id}/… or /api/coaches/{id}/…), which is exactly why they
    // still need a check: the owner id being mine says nothing about the plan
    // id next to it being mine too. Both parties are allowed, because the coach
    // wrote the plan and the client lives by it.

    @Query("""
            SELECT COUNT(p) FROM DietPlan p
            LEFT JOIN p.client client LEFT JOIN client.user clientUser
            LEFT JOIN p.coach coach   LEFT JOIN coach.user coachUser
            WHERE p.id = :id AND (clientUser.id = :userId OR coachUser.id = :userId)
            """)
    long dietPlanVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    @Query("""
            SELECT COUNT(r) FROM DietPlanRequest r
            LEFT JOIN r.client client LEFT JOIN client.user clientUser
            LEFT JOIN r.coach coach   LEFT JOIN coach.user coachUser
            WHERE r.id = :id AND (clientUser.id = :userId OR coachUser.id = :userId)
            """)
    long dietPlanRequestVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    @Query("""
            SELECT COUNT(l) FROM GroceryList l
            LEFT JOIN l.client client LEFT JOIN client.user clientUser
            LEFT JOIN l.coach coach   LEFT JOIN coach.user coachUser
            WHERE l.id = :id AND (clientUser.id = :userId OR coachUser.id = :userId)
            """)
    long groceryListVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /** Reached through its list, so ticking an item off requires the list to be
     *  yours — not merely some list of yours to be named alongside it. */
    @Query("""
            SELECT COUNT(i) FROM GroceryItem i
            LEFT JOIN i.groceryList list
            LEFT JOIN list.client client LEFT JOIN client.user clientUser
            LEFT JOIN list.coach coach   LEFT JOIN coach.user coachUser
            WHERE i.id = :id AND (clientUser.id = :userId OR coachUser.id = :userId)
            """)
    long groceryItemVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    @Query("""
            SELECT COUNT(r) FROM GroceryListRequest r
            LEFT JOIN r.client client LEFT JOIN client.user clientUser
            LEFT JOIN r.coach coach   LEFT JOIN coach.user coachUser
            WHERE r.id = :id AND (clientUser.id = :userId OR coachUser.id = :userId)
            """)
    long groceryListRequestVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    @Query("""
            SELECT COUNT(r) FROM WorkoutPlanRequest r
            LEFT JOIN r.client client LEFT JOIN client.user clientUser
            LEFT JOIN r.coach coach   LEFT JOIN coach.user coachUser
            WHERE r.id = :id AND (clientUser.id = :userId OR coachUser.id = :userId)
            """)
    long workoutPlanRequestVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /** A coach's private reusable template. Not the client's — a template is
     *  the coach's working material, not anything a client was given. */
    @Query("""
            SELECT COUNT(t) FROM DietTemplate t
            LEFT JOIN t.coach coach LEFT JOIN coach.user coachUser
            WHERE t.id = :id AND coachUser.id = :userId
            """)
    long dietTemplateOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    @Query("""
            SELECT COUNT(t) FROM GroceryTemplate t
            LEFT JOIN t.coach coach LEFT JOIN coach.user coachUser
            WHERE t.id = :id AND coachUser.id = :userId
            """)
    long groceryTemplateOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    @Query("""
            SELECT COUNT(t) FROM WorkoutTemplate t
            LEFT JOIN t.coach coach LEFT JOIN coach.user coachUser
            WHERE t.id = :id AND coachUser.id = :userId
            """)
    long workoutTemplateOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    // ── the rest of the long tail ───────────────────────────────────────────

    /** The coach who uploaded it. Admins review certifications and reach them
     *  by the route rule, not through here. */
    @Query("""
            SELECT COUNT(c) FROM CoachCertification c
            LEFT JOIN c.coach coach LEFT JOIN coach.user coachUser
            WHERE c.id = :id AND coachUser.id = :userId
            """)
    long certificationOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    /** The coach whose portfolio it is. */
    @Query("""
            SELECT COUNT(p) FROM CoachPortfolioPhoto p
            LEFT JOIN p.coach coach LEFT JOIN coach.user coachUser
            WHERE p.id = :id AND coachUser.id = :userId
            """)
    long portfolioPhotoOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    /** A stored run, by its owner (My Runs, phase_cf). */
    @Query("SELECT count(r) FROM Run r WHERE r.id = :id AND r.user.id = :userId")
    long runOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    /** Whoever was charged. A penalty can fall on a client, a coach or a gym —
     *  which of the three is null on any given row is exactly why the payer is
     *  matched against all of them rather than assumed. */
    @Query("""
            SELECT COUNT(c) FROM PenaltyCharge c
            LEFT JOIN c.client client LEFT JOIN client.user clientUser
            LEFT JOIN c.coach coach   LEFT JOIN coach.user coachUser
            LEFT JOIN c.gym gym       LEFT JOIN gym.manager manager
            WHERE c.id = :id AND (clientUser.id = :userId
                               OR coachUser.id = :userId
                               OR manager.id = :userId)
            """)
    long penaltyChargeVisibleTo(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * Whose reading this is, so the caller can be run through the same
     * relationship test as any other client data.
     *
     * <p>Returns the client rather than a yes/no because a coach annotating a
     * client's weight is reaching client data by relationship, and that rule
     * already exists — duplicating it here would be a second copy to keep in
     * step. Null when there is no such metric.
     */
    @Query("SELECT m.client.id FROM HealthMetric m WHERE m.id = :id")
    Long healthMetricClientId(@Param("id") Long id);

    /** The client waiting. Leaving a queue and taking an offered place are both
     *  theirs alone. */
    @Query("""
            SELECT COUNT(e) FROM WaitlistEntry e
            LEFT JOIN e.client client LEFT JOIN client.user clientUser
            WHERE e.id = :id AND clientUser.id = :userId
            """)
    long waitlistEntryOwnedBy(@Param("id") Long id, @Param("userId") Long userId);

    /** Either party to the booking, or the gym behind an affiliated coach.
     *  Both sides answer these — a reschedule can be proposed by either and is
     *  approved by the other — so this is visibility, and which of them may
     *  approve a given request stays with the service. */
    @Query("""
            SELECT COUNT(r) FROM RescheduleRequest r
            LEFT JOIN r.booking booking
            LEFT JOIN booking.client client    LEFT JOIN client.user clientUser
            LEFT JOIN booking.coach coach      LEFT JOIN coach.user coachUser
            LEFT JOIN coach.affiliatedGym gym  LEFT JOIN gym.manager manager
            WHERE r.id = :id AND (clientUser.id = :userId
                               OR coachUser.id = :userId
                               OR manager.id = :userId)
            """)
    long rescheduleRequestVisibleTo(@Param("id") Long id, @Param("userId") Long userId);
}
