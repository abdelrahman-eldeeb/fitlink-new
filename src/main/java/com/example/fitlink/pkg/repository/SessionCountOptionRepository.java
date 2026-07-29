package com.example.fitlink.pkg.repository;

import com.example.fitlink.pkg.model.SessionCountOption;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SessionCountOptionRepository extends JpaRepository<SessionCountOption, Long> {

    List<SessionCountOption> findByIsActiveTrueOrderBySessionCountAsc();

    boolean existsBySessionCount(Integer sessionCount);
}
