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

    /** Closes a real gap: registration is one-time, but nothing previously
     *  let a returning user sign back in. The frontend's Google OAuth flow
     *  calls this with whatever googleId Google returns - if it matches an
     *  existing account, that account logs in; otherwise the frontend
     *  should fall back to registration. */
    UserResponse login(String googleId);

    /** Alternative to login() for accounts that registered with a password
     *  instead of (or in addition to) Google. Throws on either a wrong
     *  email OR a wrong password - never reveals which one was wrong, so
     *  an attacker can't use the error to enumerate valid emails. */
    UserResponse loginWithPassword(String email, String password);

    /** Admin-only — creates another admin directly, no approval needed. */
    UserResponse createAdmin(UserDtos.CreateAdminRequest request);
}
