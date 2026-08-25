package com.example.fitlink.nutrition.repository;

import com.example.fitlink.nutrition.model.GroceryList;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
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
}
