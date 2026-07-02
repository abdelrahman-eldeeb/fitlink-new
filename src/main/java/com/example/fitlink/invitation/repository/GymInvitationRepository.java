package com.example.fitlink.invitation.repository;

import com.example.fitlink.invitation.model.GymInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface GymInvitationRepository extends JpaRepository<GymInvitation, Long> {
    List<GymInvitation> findByGymId(Long gymId);
    List<GymInvitation> findByCoachId(Long coachProfileId);
}
