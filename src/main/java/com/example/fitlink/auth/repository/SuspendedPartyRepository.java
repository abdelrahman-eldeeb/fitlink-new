package com.example.fitlink.auth.repository;

import com.example.fitlink.user.model.User;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Who a record concerns, among the suspended — for SuspendedParties (owner
 * rule 2026-09-19: no interaction with a suspended account).
 *
 * <p>One query per kind of record, each answering with the <em>suspended</em>
 * users among its parties: the client (by their user), the coach (by theirs),
 * the gym (by its manager). Almost always an empty list, which is the whole
 * point of asking the database rather than loading the record: the ordinary
 * request pays one indexed lookup and nothing else.
 *
 * <p>Each party is its own subquery, so an optional half — a booking still
 * waiting for a coach, a class with nobody named to teach it — simply adds
 * nobody instead of dropping the row (see the LEFT JOIN note on
 * AccessLinkRepository).
 */
public interface SuspendedPartyRepository extends Repository<User, Long> {

    String SUSPENDED = "u.status = com.example.fitlink.user.model.UserStatus.SUSPENDED";

    // ── the accounts themselves, when a body names one ──────────────────────

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT c.user.id FROM CoachProfile c WHERE c.id = :id)")
    List<User> coach(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT g.manager.id FROM Gym g WHERE g.id = :id)")
    List<User> gym(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT c.user.id FROM ClientProfile c WHERE c.id = :id)")
    List<User> client(@Param("id") Long id);

    // ── what two people already share ───────────────────────────────────────

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT b.client.user.id FROM Booking b WHERE b.id = :id)"
            + " OR u.id IN (SELECT b.coach.user.id FROM Booking b WHERE b.id = :id))")
    List<User> booking(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT r.client.user.id FROM ClassRegistration r WHERE r.id = :id)"
            + " OR u.id IN (SELECT r.classSchedule.gym.manager.id FROM ClassRegistration r WHERE r.id = :id))")
    List<User> classRegistration(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT p.client.user.id FROM ClientPackage p WHERE p.id = :id)"
            + " OR u.id IN (SELECT p.coach.user.id FROM ClientPackage p WHERE p.id = :id))")
    List<User> clientPackage(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT m.client.user.id FROM ClientMembership m WHERE m.id = :id)"
            + " OR u.id IN (SELECT m.gym.manager.id FROM ClientMembership m WHERE m.id = :id))")
    List<User> clientMembership(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT i.client.user.id FROM CoachInquiry i WHERE i.id = :id)"
            + " OR u.id IN (SELECT i.coach.user.id FROM CoachInquiry i WHERE i.id = :id))")
    List<User> inquiry(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT i.coach.user.id FROM GymInvitation i WHERE i.id = :id)"
            + " OR u.id IN (SELECT i.gym.manager.id FROM GymInvitation i WHERE i.id = :id))")
    List<User> invitation(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT a.coach.user.id FROM CoachApplication a WHERE a.id = :id)"
            + " OR u.id IN (SELECT a.gymPosition.gym.manager.id FROM CoachApplication a WHERE a.id = :id))")
    List<User> application(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT r.booking.client.user.id FROM RescheduleRequest r WHERE r.id = :id)"
            + " OR u.id IN (SELECT r.booking.coach.user.id FROM RescheduleRequest r WHERE r.id = :id))")
    List<User> rescheduleRequest(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT r.client.user.id FROM DietPlanRequest r WHERE r.id = :id)"
            + " OR u.id IN (SELECT r.coach.user.id FROM DietPlanRequest r WHERE r.id = :id))")
    List<User> dietPlanRequest(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT r.client.user.id FROM GroceryListRequest r WHERE r.id = :id)"
            + " OR u.id IN (SELECT r.coach.user.id FROM GroceryListRequest r WHERE r.id = :id))")
    List<User> groceryListRequest(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT r.client.user.id FROM WorkoutPlanRequest r WHERE r.id = :id)"
            + " OR u.id IN (SELECT r.coach.user.id FROM WorkoutPlanRequest r WHERE r.id = :id))")
    List<User> workoutPlanRequest(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT w.client.user.id FROM WaitlistEntry w WHERE w.id = :id)"
            + " OR u.id IN (SELECT w.availabilitySlot.coach.user.id FROM WaitlistEntry w WHERE w.id = :id)"
            + " OR u.id IN (SELECT w.classSchedule.gym.manager.id FROM WaitlistEntry w WHERE w.id = :id))")
    List<User> waitlistEntry(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT m.client.user.id FROM HealthMetric m WHERE m.id = :id)")
    List<User> healthMetric(@Param("id") Long id);

    // ── what one account offers ─────────────────────────────────────────────

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT s.gym.manager.id FROM ClassSchedule s WHERE s.id = :id)")
    List<User> classSchedule(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT s.coach.user.id FROM AvailabilitySlot s WHERE s.id = :id)")
    List<User> availabilitySlot(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT p.coach.user.id FROM CoachPackage p WHERE p.id = :id)")
    List<User> coachPackage(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT t.gym.manager.id FROM MembershipTier t WHERE t.id = :id)")
    List<User> membershipTier(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED
            + " AND u.id IN (SELECT p.gym.manager.id FROM GymPosition p WHERE p.id = :id)")
    List<User> gymPosition(@Param("id") Long id);

    @Query("SELECT u FROM User u WHERE " + SUSPENDED + " AND ("
            + " u.id IN (SELECT p.coach.user.id FROM LoyaltyPerk p WHERE p.id = :id)"
            + " OR u.id IN (SELECT p.gym.manager.id FROM LoyaltyPerk p WHERE p.id = :id))")
    List<User> loyaltyPerk(@Param("id") Long id);
}
