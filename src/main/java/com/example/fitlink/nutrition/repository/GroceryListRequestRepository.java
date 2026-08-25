package com.example.fitlink.nutrition.repository;

import com.example.fitlink.nutrition.model.DietPlanRequestStatus;
import com.example.fitlink.nutrition.model.GroceryListRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface GroceryListRequestRepository extends JpaRepository<GroceryListRequest, Long> {

    @Query("SELECT r FROM GroceryListRequest r WHERE r.client.id = :clientId ORDER BY r.listDate DESC")
    List<GroceryListRequest> findByClientId(@Param("clientId") Long clientId);

    /** Mirrors the partial unique index: DECLINED is not a live request, so a
     *  declined day is free to be asked for again. */
    @Query("SELECT r FROM GroceryListRequest r WHERE r.client.id = :clientId "
            + "AND r.listDate = :listDate AND r.status <> 'DECLINED'")
    Optional<GroceryListRequest> findLiveByClientIdAndListDate(@Param("clientId") Long clientId,
                                                               @Param("listDate") LocalDate listDate);

    /** The coach's inbox, soonest day first — the day nearest to arriving is
     *  the one they most need to write. */
    @Query("SELECT r FROM GroceryListRequest r WHERE r.coach.id = :coachId AND r.status = :status "
            + "ORDER BY r.listDate ASC")
    List<GroceryListRequest> findByCoachIdAndStatus(@Param("coachId") Long coachId,
                                                    @Param("status") DietPlanRequestStatus status);

    @Query("SELECT r FROM GroceryListRequest r WHERE r.coach.id = :coachId ORDER BY r.listDate DESC")
    List<GroceryListRequest> findByCoachId(@Param("coachId") Long coachId);
}
