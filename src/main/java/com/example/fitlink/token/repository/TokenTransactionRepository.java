package com.example.fitlink.token.repository;

import com.example.fitlink.token.model.TokenTransaction;
import com.example.fitlink.token.model.TokenTransaction.ReferenceType;
import com.example.fitlink.token.model.TokenTransaction.Type;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TokenTransactionRepository extends JpaRepository<TokenTransaction, Long> {

    Optional<TokenTransaction> findByReferenceTypeAndReferenceIdAndType(
            ReferenceType referenceType, Long referenceId, Type type);

    boolean existsByReferenceTypeAndReferenceIdAndType(ReferenceType referenceType, Long referenceId, Type type);

    List<TokenTransaction> findByReferenceTypeAndReferenceIdAndTypeOrderByIdAsc(
            ReferenceType referenceType, Long referenceId, Type type);

    /** The Token payments and refunds of many things bought, in one query —
     *  for the admin payout queue's "paid with Tokens" (no query per row). */
    @Query("""
            SELECT t FROM TokenTransaction t
             WHERE t.referenceType = :referenceType AND t.referenceId IN :referenceIds
               AND t.type IN (com.example.fitlink.token.model.TokenTransaction.Type.PAYMENT,
                              com.example.fitlink.token.model.TokenTransaction.Type.REFUND)
            """)
    List<TokenTransaction> findSpendsAndRefunds(@Param("referenceType") ReferenceType referenceType,
                                                @Param("referenceIds") List<Long> referenceIds);

    Page<TokenTransaction> findByClientProfileIdOrderByIdDesc(Long clientProfileId, Pageable pageable);

    /** Admin's ledger view: every filter optional. */
    @Query("""
            SELECT t FROM TokenTransaction t
             WHERE (:clientId IS NULL OR t.clientProfileId = :clientId)
               AND (:type IS NULL OR t.type = :type)
             ORDER BY t.id DESC
            """)
    Page<TokenTransaction> search(@Param("clientId") Long clientId, @Param("type") Type type, Pageable pageable);
}
