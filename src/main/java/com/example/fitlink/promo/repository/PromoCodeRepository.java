package com.example.fitlink.promo.repository;

import com.example.fitlink.promo.dto.PromoDtos.AudienceOption;
import com.example.fitlink.promo.model.PromoCode;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PromoCodeRepository extends JpaRepository<PromoCode, Long> {

    Optional<PromoCode> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    @Query("SELECT p FROM PromoCode p ORDER BY p.createdAt DESC")
    List<PromoCode> findAllOrderByCreatedAtDesc();

    @Query("SELECT p FROM PromoCode p WHERE p.ownerClientProfile.id = :clientProfileId ORDER BY p.createdAt DESC")
    List<PromoCode> findByOwnerClientProfileId(@Param("clientProfileId") Long clientProfileId);

    /** phase_ay — whether a CLIENT_LIST code names this client. */
    @Query("SELECT COUNT(c) > 0 FROM PromoCode p JOIN p.allowedClients c "
            + "WHERE p.id = :promoCodeId AND c.id = :clientProfileId")
    boolean isAllowedClient(@Param("promoCodeId") Long promoCodeId,
                            @Param("clientProfileId") Long clientProfileId);

    // ── phase_ay: the admin's audience picker ───────────────────────────────
    // Contains-match on name or email, lower-cased pattern from the caller.

    @Query("SELECT new com.example.fitlink.promo.dto.PromoDtos$AudienceOption(c.id, u.fullName, u.email) "
            + "FROM ClientProfile c JOIN c.user u "
            + "WHERE LOWER(u.fullName) LIKE :pattern OR LOWER(u.email) LIKE :pattern ORDER BY u.fullName")
    List<AudienceOption> searchClientOptions(@Param("pattern") String pattern, Pageable page);

    @Query("SELECT new com.example.fitlink.promo.dto.PromoDtos$AudienceOption(c.id, u.fullName, u.email) "
            + "FROM CoachProfile c JOIN c.user u "
            + "WHERE LOWER(u.fullName) LIKE :pattern OR LOWER(u.email) LIKE :pattern ORDER BY u.fullName")
    List<AudienceOption> searchCoachOptions(@Param("pattern") String pattern, Pageable page);

    @Query("SELECT new com.example.fitlink.promo.dto.PromoDtos$AudienceOption(g.id, g.businessName, g.city) "
            + "FROM Gym g JOIN g.manager m "
            + "WHERE LOWER(g.businessName) LIKE :pattern OR LOWER(m.email) LIKE :pattern ORDER BY g.businessName")
    List<AudienceOption> searchGymOptions(@Param("pattern") String pattern, Pageable page);

    /**
     * The same code, locked for the duration of a redemption.
     *
     * <p>Redemption limits are counted and then acted on, and without this every
     * one of them is a check-then-act: two concurrent redemptions of a
     * single-use code both count zero and both insert. A unique index cannot
     * stand in, because the caps are "at most N" and an index can only say "at
     * most 1" — so the code row is the thing that serialises, exactly as
     * platform_account does for the money balance.
     *
     * <p>Take this lock BEFORE reading any redemption count, or the count is
     * from before the lock and the lock protects nothing.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PromoCode p WHERE p.id = :id")
    Optional<PromoCode> findByIdForUpdate(@Param("id") Long id);
}
