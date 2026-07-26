package com.example.fitlink.sessiontype.repository;

import com.example.fitlink.sessiontype.model.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SessionTypeRepository extends JpaRepository<SessionType, Long> {
    List<SessionType> findByCategoryAndIsActiveTrue(SessionCategory category);
    List<SessionType> findByIsActiveTrue();
    Optional<SessionType> findFirstByCategoryAndNameContainingIgnoreCase(SessionCategory category, String namePart);
}
