package com.example.fitlink.referral.service;

import com.example.fitlink.referral.dto.ReferralDtos.ReferralSummaryResponse;
import com.example.fitlink.user.model.ClientProfile;

public interface ReferralService {

    /** A fresh code guaranteed not to collide with an existing client's. */
    String generateUniqueReferralCode();

    /** Called once, right after a new client is persisted. No-ops silently
     *  if referralCodeUsed is blank or doesn't match any client — an invalid
     *  code should never block registration. */
    void applyReferralOnRegistration(ClientProfile newClient, String referralCodeUsed);

    ReferralSummaryResponse getSummary(Long clientProfileId);
}
