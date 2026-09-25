package com.example.fitlink.token.repository;

import com.example.fitlink.token.model.TokenSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;

public interface TokenSettingsRepository extends JpaRepository<TokenSettings, Short> {

    /** Puts the default row back when it is missing (a fresh or truncated database). */
    @Modifying
    @Query(value = "INSERT INTO token_settings (id, token_value_egp) VALUES (1, :value) "
            + "ON CONFLICT (id) DO NOTHING", nativeQuery = true)
    int ensure(@Param("value") BigDecimal value);
}
