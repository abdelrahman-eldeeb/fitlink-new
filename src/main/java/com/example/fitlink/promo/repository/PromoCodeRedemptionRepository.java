package com.example.fitlink.promo.repository;

import com.example.fitlink.promo.model.PromoCodeRedemption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PromoCodeRedemptionRepository extends JpaRepository<PromoCodeRedemption, Long> {

    @Query("SELECT r FROM PromoCodeRedemption r WHERE r.promoCode.id = :promoCodeId ORDER BY r.redeemedAt DESC")
    List<PromoCodeRedemption> findByPromoCodeId(@Param("promoCodeId") Long promoCodeId);

    @Query("SELECT COUNT(r) FROM PromoCodeRedemption r WHERE r.promoCode.id = :promoCodeId")
    long countByPromoCodeId(@Param("promoCodeId") Long promoCodeId);

    boolean existsByPromoCodeId(Long promoCodeId);

    /** phase_ap — how many times this one client has used this one code. */
    @Query("SELECT COUNT(r) FROM PromoCodeRedemption r "
         + "WHERE r.promoCode.id = :promoCodeId AND r.client.id = :clientProfileId")
    long countByPromoCodeIdAndClientId(@Param("promoCodeId") Long promoCodeId,
                                       @Param("clientProfileId") Long clientProfileId);

    @Query("SELECT COALESCE(SUM(r.discountAmount), 0) FROM PromoCodeRedemption r WHERE r.promoCode.id = :promoCodeId")
    java.math.BigDecimal sumDiscountByPromoCodeId(@Param("promoCodeId") Long promoCodeId);
}
