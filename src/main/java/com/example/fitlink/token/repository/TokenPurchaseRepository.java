package com.example.fitlink.token.repository;

import com.example.fitlink.token.model.TokenPurchase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TokenPurchaseRepository extends JpaRepository<TokenPurchase, Long> {

    Optional<TokenPurchase> findByProviderAndProviderReference(String provider, String providerReference);

    /**
     * The claim that credits a purchase exactly once: PENDING → PAID. A webhook
     * and the client's own confirm arriving together, or the gateway resending,
     * each try it; one gets 1 and credits the Tokens, the rest get 0.
     * Clears the persistence context so the purchase is read back as PAID.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE token_purchases SET status = 'PAID', paid_at = now(), failure_reason = NULL "
            + "WHERE id = :id AND status = 'PENDING'", nativeQuery = true)
    int claimPaid(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE token_purchases SET status = 'FAILED', failure_reason = :reason "
            + "WHERE id = :id AND status = 'PENDING'", nativeQuery = true)
    int markFailed(@Param("id") Long id, @Param("reason") String reason);
}
