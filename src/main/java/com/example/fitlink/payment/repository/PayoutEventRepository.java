package com.example.fitlink.payment.repository;

import com.example.fitlink.payment.model.PayoutEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface PayoutEventRepository
        extends JpaRepository<PayoutEvent, Long>, JpaSpecificationExecutor<PayoutEvent> {

    List<PayoutEvent> findByPaymentIdOrderByIdAsc(Long paymentId);

    List<PayoutEvent> findByClientMembershipIdOrderByIdAsc(Long clientMembershipId);

    /** Send attempts (PROCESSING / SENT / FAILED) for a page of payments. */
    List<PayoutEvent> findByPaymentIdInAndNewStateIn(java.util.Collection<Long> paymentIds,
                                                     java.util.Collection<String> states);

    List<PayoutEvent> findByClientMembershipIdInAndNewStateIn(java.util.Collection<Long> membershipIds,
                                                              java.util.Collection<String> states);
}
