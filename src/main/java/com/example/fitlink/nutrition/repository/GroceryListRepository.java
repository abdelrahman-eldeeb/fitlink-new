package com.example.fitlink.nutrition.repository;

import com.example.fitlink.nutrition.model.GroceryList;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface GroceryListRepository extends JpaRepository<GroceryList, Long> {

    /** The client's whole history, newest day first. The three buckets are cut
     *  from this in the service — they are date arithmetic, not three queries. */
    @Query("SELECT l FROM GroceryList l WHERE l.client.id = :clientId ORDER BY l.listDate DESC")
    List<GroceryList> findByClientId(@Param("clientId") Long clientId);

    /** The one-list-per-day lookup, behind every write on the client's side. */
    @Query("SELECT l FROM GroceryList l WHERE l.client.id = :clientId AND l.listDate = :listDate")
    Optional<GroceryList> findByClientIdAndListDate(@Param("clientId") Long clientId,
                                                    @Param("listDate") LocalDate listDate);

    /** What this coach has written, for their own screen. */
    @Query("SELECT l FROM GroceryList l WHERE l.coach.id = :coachId ORDER BY l.listDate DESC")
    List<GroceryList> findByCoachId(@Param("coachId") Long coachId);

    /** One client's lists as their coach sees them — the coach may only read
     *  the days they wrote, so the client's own lists stay out of this. */
    @Query("SELECT l FROM GroceryList l WHERE l.coach.id = :coachId AND l.client.id = :clientId "
            + "ORDER BY l.listDate DESC")
    List<GroceryList> findByCoachIdAndClientId(@Param("coachId") Long coachId,
                                               @Param("clientId") Long clientId);

    /** How many lists this coach has started for this client since midnight.
     *
     *  <p>The daily cap counts creations, not saves: a coach gets one new list
     *  per client per calendar day, and may keep editing the one they wrote.
     *  Blocking edits would make a typo uncorrectable until tomorrow, which
     *  punishes care rather than volume.
     *
     *  <p>Bounded by createdAt rather than listDate on purpose — the cap is on
     *  the act of writing, so writing tomorrow's list today spends today's
     *  allowance. That is what makes it reset at midnight rather than roll. */
    @Query("SELECT COUNT(p) FROM GroceryList p WHERE p.coach.id = :coachId "
            + "AND p.client.id = :clientId AND p.createdAt >= :since")
    long countCreatedByCoachForClientSince(@Param("coachId") Long coachId,
                                           @Param("clientId") Long clientId,
                                           @Param("since") LocalDateTime since);
}
