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

    /** What uq_gym_invitation (phase_bm) holds unique: this gym, coach and
     *  position in any status but WITHDRAWN. */
    @Query("""
            SELECT CASE WHEN COUNT(i) > 0 THEN true ELSE false END FROM GymInvitation i
            WHERE i.gym.id = :gymId AND i.coach.id = :coachProfileId AND i.position.id = :positionId
              AND i.status <> com.example.fitlink.invitation.model.InvitationStatus.WITHDRAWN
            """)
    boolean existsLive(@Param("gymId") Long gymId, @Param("coachProfileId") Long coachProfileId,
                       @Param("positionId") Long positionId);
}
