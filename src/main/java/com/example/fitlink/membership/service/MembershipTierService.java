package com.example.fitlink.membership.service;

import com.example.fitlink.membership.dto.MembershipDtos.CreateMembershipTierRequest;
import com.example.fitlink.membership.dto.MembershipDtos.MembershipTierResponse;

import java.util.List;

public interface MembershipTierService {

    MembershipTierResponse create(Long gymId, CreateMembershipTierRequest request);

    List<MembershipTierResponse> listForGym(Long gymId);

    MembershipTierResponse deactivate(Long membershipTierId);

    MembershipTierResponse activate(Long membershipTierId);

    /** Removes the tier for good. Only possible while nobody has bought it —
     *  deactivate is the way to retire one that has already been sold. */
    void delete(Long membershipTierId);
}
