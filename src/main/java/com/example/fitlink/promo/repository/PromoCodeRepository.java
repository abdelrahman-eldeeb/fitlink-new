package com.example.fitlink.promo.repository;

import com.example.fitlink.promo.model.PromoCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PromoCodeRepository extends JpaRepository<PromoCode, Long> {

    Optional<PromoCode> findByCodeIgnoreCase(String code);

    @Query("SELECT p FROM PromoCode p ORDER BY p.createdAt DESC")
    List<PromoCode> findAllOrderByCreatedAtDesc();
}
