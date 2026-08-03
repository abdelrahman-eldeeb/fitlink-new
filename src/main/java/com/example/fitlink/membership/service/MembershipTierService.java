package com.example.fitlink.membership.service;

import com.example.fitlink.membership.dto.MembershipDtos.CreateMembershipTierRequest;
import com.example.fitlink.membership.dto.MembershipDtos.MembershipTierResponse;

import java.util.List;

public interface MembershipTierService {

    MembershipTierResponse create(Long gymId, CreateMembershipTierRequest request);

    List<MembershipTierResponse> listForGym(Long gymId);

    MembershipTierResponse deactivate(Long membershipTierId);

    MembershipTierResponse activate(Long membershipTierId);
}
