package com.example.fitlink.specialty.repository;

import com.example.fitlink.specialty.model.Specialty;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SpecialtyRepository extends JpaRepository<Specialty, Long> {

    List<Specialty> findByIsActiveTrue();

    boolean existsByNameIgnoreCase(String name);
}
