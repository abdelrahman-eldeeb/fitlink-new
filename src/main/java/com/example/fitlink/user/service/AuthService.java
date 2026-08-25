package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos;
import com.example.fitlink.user.dto.UserDtos.RegisterClientRequest;
import com.example.fitlink.user.dto.UserDtos.RegisterCoachRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;

public interface AuthService {

    /** US-01a — client is created ACTIVE immediately, no admin step. */
    UserResponse registerClient(RegisterClientRequest request);

    /** US-01b — coach is created with a PENDING CoachProfile awaiting US-10a review. */
    UserResponse registerCoach(RegisterCoachRequest request);

    /** Email + password sign-in. Throws on either a wrong
     *  email OR a wrong password - never reveals which one was wrong, so
     *  an attacker can't use the error to enumerate valid emails. */
    UserResponse loginWithPassword(String email, String password);

    /** Admin-only — creates another admin directly, no approval needed. */
    UserResponse createAdmin(UserDtos.CreateAdminRequest request);
}
