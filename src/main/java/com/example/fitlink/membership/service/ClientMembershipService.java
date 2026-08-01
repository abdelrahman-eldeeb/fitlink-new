package com.example.fitlink.membership.service;

import com.example.fitlink.membership.dto.MembershipDtos.ClientMembershipResponse;
import com.example.fitlink.membership.dto.MembershipDtos.GymMembershipPurchaseResponse;
import com.example.fitlink.membership.dto.MembershipDtos.PurchaseMembershipRequest;

import java.util.List;

public interface ClientMembershipService {

    /** US-15a — simulated payment, same convention as coach package purchase. */
    ClientMembershipResponse purchase(PurchaseMembershipRequest request);

    List<ClientMembershipResponse> listForClient(Long clientProfileId);

    /** Cash memberships awaiting the gym's confirmation that they were paid. */
    List<GymMembershipPurchaseResponse> listPendingPaymentsForGym(Long gymId);

    /** Gym confirms the cash arrived — activates the membership. */
    ClientMembershipResponse confirmPayment(Long clientMembershipId);

    /** Gym says the money never arrived — the purchase is voided. */
    ClientMembershipResponse rejectPayment(Long clientMembershipId);

    /** Auto-rejects cash purchases nobody confirmed within afterDays.
     *  Returns how many were swept. */
    int sweepStalePendingPayments(int afterDays);

    List<GymMembershipPurchaseResponse> listForGym(Long gymId);
}
