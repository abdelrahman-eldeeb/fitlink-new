package com.example.fitlink.auth.repository;

import com.example.fitlink.booking.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /** A session, past or present, between this coach and this client. */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.client.id = :clientProfileId AND b.coach.user.id = :coachUserId
            """)
    long bookingsBetween(@Param("coachUserId") Long coachUserId,
                         @Param("clientProfileId") Long clientProfileId);

    /** A package the client bought from this coach. Separate from bookings
     *  because a package can be bought before any session is booked, and the
     *  coach needs the client's details to plan it. */
    @Query("""
            SELECT COUNT(p) FROM ClientPackage p
            WHERE p.client.id = :clientProfileId AND p.coach.user.id = :coachUserId
            """)
    long packagesBetween(@Param("coachUserId") Long coachUserId,
                         @Param("clientProfileId") Long clientProfileId);

    /** A membership at a gym this person manages. */
    @Query("""
            SELECT COUNT(m) FROM ClientMembership m
            WHERE m.client.id = :clientProfileId AND m.gym.manager.id = :managerUserId
            """)
    long membershipsAtGym(@Param("managerUserId") Long managerUserId,
                          @Param("clientProfileId") Long clientProfileId);

    /** A place in one of this gym's classes. */
    @Query("""
            SELECT COUNT(r) FROM ClassRegistration r
            WHERE r.client.id = :clientProfileId
              AND r.classSchedule.gym.manager.id = :managerUserId
            """)
    long classRegistrationsAtGym(@Param("managerUserId") Long managerUserId,
                                 @Param("clientProfileId") Long clientProfileId);

    /** A session run by one of this gym's affiliated coaches — the gym desk
     *  settles those, so it has to be able to see them. */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.client.id = :clientProfileId
              AND b.coach.affiliatedGym.manager.id = :managerUserId
            """)
    long bookingsAtGym(@Param("managerUserId") Long managerUserId,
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
}
