package com.example.fitlink.platform.repository;

import com.example.fitlink.platform.model.PlatformAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface PlatformAccountRepository extends JpaRepository<PlatformAccount, Short> {

    /**
     * The escrow balance, locked for update.
     *
     * <p>Every card payment in the system credits this one row and every scan
     * debits it, so it is the single hottest write in the ledger. Read-modify-
     * write on a shared row without a lock is the textbook lost-update: two
     * concurrent releases both read the same balance and the second overwrites
     * the first, quietly minting money. A pessimistic row lock serialises them.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM PlatformAccount a WHERE a.id = 1")
    Optional<PlatformAccount> lockSingleton();

    @Query("SELECT a FROM PlatformAccount a WHERE a.id = 1")
    Optional<PlatformAccount> findSingleton();
}
