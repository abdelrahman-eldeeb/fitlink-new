package com.example.fitlink.promo.repository;

import com.example.fitlink.promo.model.PromoCodeRedemption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PromoCodeRedemptionRepository extends JpaRepository<PromoCodeRedemption, Long> {

    @Query("SELECT r FROM PromoCodeRedemption r WHERE r.promoCode.id = :promoCodeId ORDER BY r.redeemedAt DESC")
    List<PromoCodeRedemption> findByPromoCodeId(@Param("promoCodeId") Long promoCodeId);

    // Every count below is of uses still spent. A use given back by a
    // cancellation (phase_av) keeps its row but stops counting toward any limit.

    @Query("SELECT COUNT(r) FROM PromoCodeRedemption r "
         + "WHERE r.promoCode.id = :promoCodeId AND r.useReturned = false")
    long countByPromoCodeId(@Param("promoCodeId") Long promoCodeId);

    @Query("SELECT COUNT(r) > 0 FROM PromoCodeRedemption r "
         + "WHERE r.promoCode.id = :promoCodeId AND r.useReturned = false")
    boolean existsByPromoCodeId(@Param("promoCodeId") Long promoCodeId);

    /** phase_av — uses given back by a cancellation, for the admin's stats. */
    @Query("SELECT COUNT(r) FROM PromoCodeRedemption r "
         + "WHERE r.promoCode.id = :promoCodeId AND r.useReturned = true")
    long countReturnedByPromoCodeId(@Param("promoCodeId") Long promoCodeId);

    /** phase_ap — how many times this one client has used this one code. */
    @Query("SELECT COUNT(r) FROM PromoCodeRedemption r "
         + "WHERE r.promoCode.id = :promoCodeId AND r.client.id = :clientProfileId "
         + "AND r.useReturned = false")
    long countByPromoCodeIdAndClientId(@Param("promoCodeId") Long promoCodeId,
                                       @Param("clientProfileId") Long clientProfileId);

    @Query("SELECT COALESCE(SUM(r.discountAmount), 0) FROM PromoCodeRedemption r "
         + "WHERE r.promoCode.id = :promoCodeId AND r.useReturned = false")
    java.math.BigDecimal sumDiscountByPromoCodeId(@Param("promoCodeId") Long promoCodeId);

    /**
     * phase_av — closes whatever redemption is still open against one booking,
     * class place, package or membership, giving the use back or not.
     *
     * <p>{@code cancelled_at IS NULL} is what makes this idempotent: a second
     * cancel, a retry, or two cancels racing each other find the row already
     * closed and change nothing — Postgres re-checks the condition after
     * waiting on the first one's row lock. It also leaves alone the closed
     * redemption of an earlier, cancelled use of a reused class registration.
     *
     * @return how many redemptions were closed (0 when nothing was open)
     */
    // Not clearAutomatically: the callers are mid-cancellation with the booking
    // or registration loaded, and clearing would detach it under them.
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE PromoCodeRedemption r SET r.cancelledAt = :now, r.useReturned = :giveBack "
         + "WHERE r.contextType = :contextType AND r.contextId = :contextId AND r.cancelledAt IS NULL")
    int closeOpen(@Param("contextType") com.example.fitlink.promo.model.PromoContextType contextType,
                  @Param("contextId") Long contextId,
                  @Param("giveBack") boolean giveBack,
                  @Param("now") java.time.LocalDateTime now);
}
