package com.example.fitlink.membership.service;

import com.example.fitlink.membership.dto.MembershipDtos.ClientMembershipResponse;
import com.example.fitlink.membership.dto.MembershipDtos.GymMembershipPurchaseResponse;
import com.example.fitlink.membership.dto.MembershipDtos.PurchaseMembershipRequest;

import java.util.List;

public interface ClientMembershipService {

    /** US-15a — simulated payment, same convention as coach package purchase. */
    ClientMembershipResponse purchase(PurchaseMembershipRequest request);

    List<ClientMembershipResponse> listForClient(Long clientProfileId);

    List<GymMembershipPurchaseResponse> listForGym(Long gymId);
}
