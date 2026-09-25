package com.example.fitlink.token.repository;

import com.example.fitlink.token.model.TokenPackage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TokenPackageRepository extends JpaRepository<TokenPackage, Long> {

    List<TokenPackage> findByIsActiveTrueOrderBySortOrderAscIdAsc();

    List<TokenPackage> findAllByOrderBySortOrderAscIdAsc();
}
