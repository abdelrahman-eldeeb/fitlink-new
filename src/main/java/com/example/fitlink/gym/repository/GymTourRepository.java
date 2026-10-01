package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.GymTour;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface GymTourRepository extends JpaRepository<GymTour, Long> {

    @Query("SELECT t FROM GymTour t WHERE t.gym.id = :gymId")
    Optional<GymTour> findByGymId(@Param("gymId") Long gymId);

    /** Every admin edit takes this first, so two edits to one tour queue
     *  rather than both deciding the start area or the next order index. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM GymTour t WHERE t.gym.id = :gymId")
    Optional<GymTour> findByGymIdForUpdate(@Param("gymId") Long gymId);
}
