package com.example.fitlink.payment.repository;

import com.example.fitlink.payment.model.FinancialTransaction;
import com.example.fitlink.payment.model.FinancialTransactionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface FinancialTransactionRepository
        extends JpaRepository<FinancialTransaction, Long>, JpaSpecificationExecutor<FinancialTransaction> {

    List<FinancialTransaction> findByPaymentIdOrderByIdAsc(Long paymentId);

    List<FinancialTransaction> findByClientMembershipIdOrderByIdAsc(Long clientMembershipId);

    boolean existsByPaymentIdAndType(Long paymentId, FinancialTransactionType type);

    boolean existsByClientMembershipIdAndType(Long clientMembershipId, FinancialTransactionType type);

    java.util.Optional<FinancialTransaction> findFirstByPaymentIdAndTypeOrderByIdDesc(
            Long paymentId, FinancialTransactionType type);

    java.util.Optional<FinancialTransaction> findFirstByClientMembershipIdAndTypeOrderByIdDesc(
            Long clientMembershipId, FinancialTransactionType type);
}
