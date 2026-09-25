package com.example.fitlink.token.repository;

import com.example.fitlink.token.model.TokenWallet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * The balance, moved only in SQL. Every method returns plain values rather than
 * a managed entity, so nothing read here can go stale inside the transaction
 * and be written back over a concurrent movement.
 */
public interface TokenWalletRepository extends JpaRepository<TokenWallet, Long> {

    /** A wallet exists from a client's first Token movement on. */
    @Modifying
    @Query(value = "INSERT INTO token_wallets (client_profile_id) VALUES (:clientId) "
            + "ON CONFLICT (client_profile_id) DO NOTHING", nativeQuery = true)
    int ensure(@Param("clientId") Long clientId);

    /**
     * The lock every Token movement takes before it reads anything else — a
     * client's spends, refunds, purchases and admin adjustments queue behind
     * one another here, so two of them can never both see the same Tokens.
     */
    @Query(value = "SELECT balance FROM token_wallets WHERE client_profile_id = :clientId FOR UPDATE",
            nativeQuery = true)
    Integer lockBalance(@Param("clientId") Long clientId);

    /** @return 1, or 0 when it would have gone below zero (the CHECK agrees) */
    @Modifying
    @Query(value = "UPDATE token_wallets SET balance = balance + :delta, updated_at = now() "
            + "WHERE client_profile_id = :clientId AND balance + :delta >= 0", nativeQuery = true)
    int move(@Param("clientId") Long clientId, @Param("delta") int delta);

    @Query(value = "SELECT balance FROM token_wallets WHERE client_profile_id = :clientId", nativeQuery = true)
    Optional<Integer> balance(@Param("clientId") Long clientId);

    /** A client, for admin's Token screen. */
    interface ClientWalletRow {
        Long getClientProfileId();
        String getName();
        String getEmail();
        Integer getBalance();
    }

    /** Clients by name or email (blank: the biggest balances first), with their
     *  balance — zero for a client who never had a Token. */
    @Query(value = "SELECT cp.id AS clientProfileId, u.full_name AS name, u.email AS email, "
            + "COALESCE(w.balance, 0) AS balance FROM client_profiles cp JOIN users u ON u.id = cp.user_id "
            + "LEFT JOIN token_wallets w ON w.client_profile_id = cp.id "
            + "WHERE (:q = '' OR lower(u.full_name) LIKE :q OR lower(u.email) LIKE :q) "
            + "ORDER BY COALESCE(w.balance, 0) DESC, cp.id LIMIT 50", nativeQuery = true)
    java.util.List<ClientWalletRow> searchClients(@Param("q") String likeOrEmpty);

    @Query(value = "SELECT cp.id AS clientProfileId, u.full_name AS name, u.email AS email, "
            + "COALESCE(w.balance, 0) AS balance FROM client_profiles cp JOIN users u ON u.id = cp.user_id "
            + "LEFT JOIN token_wallets w ON w.client_profile_id = cp.id WHERE cp.id = :clientId", nativeQuery = true)
    Optional<ClientWalletRow> clientRow(@Param("clientId") Long clientId);
}
