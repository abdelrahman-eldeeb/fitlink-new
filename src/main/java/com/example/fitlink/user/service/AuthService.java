package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.RegisterClientRequest;
import com.example.fitlink.user.dto.UserDtos.RegisterCoachRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;

public interface AuthService {

    /** US-01a — client is created ACTIVE immediately, no admin step. */
    UserResponse registerClient(RegisterClientRequest request);

    /** US-01b — coach is created with a PENDING CoachProfile awaiting US-10a review. */
    UserResponse registerCoach(RegisterCoachRequest request);
}
