package com.example.fitlink.token.repository;

import com.example.fitlink.token.model.TokenLotMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TokenLotMovementRepository extends JpaRepository<TokenLotMovement, Long> {

    /** In the order they happened — for a PAYMENT, the order the Tokens were spent. */
    List<TokenLotMovement> findByTransactionIdOrderByIdAsc(Long transactionId);

    List<TokenLotMovement> findByTransactionIdIn(Collection<Long> transactionIds);
}
