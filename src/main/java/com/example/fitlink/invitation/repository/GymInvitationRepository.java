package com.example.fitlink.invitation.repository;

import com.example.fitlink.invitation.model.GymInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GymInvitationRepository extends JpaRepository<GymInvitation, Long> {

    @Query("SELECT i FROM GymInvitation i WHERE i.gym.id = :gymId")
    List<GymInvitation> findByGymId(@Param("gymId") Long gymId);

    @Query("SELECT i FROM GymInvitation i WHERE i.coach.id = :coachProfileId")
    List<GymInvitation> findByCoachId(@Param("coachProfileId") Long coachProfileId);
}
