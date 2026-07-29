package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.ClientDetailResponse;
import com.example.fitlink.user.dto.UserDtos.ClientProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateClientProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;

import java.util.List;

public interface UserService {

    UserResponse getUser(Long userId);

    /** Closes the "how does a client find their own clientProfileId" gap -
     *  needed before they can call any booking/payment/workout/health endpoint. */
    ClientProfileResponse getClientProfile(Long userId);

    /** Read-only client detail by clientProfileId - for a coach/gym viewing
     *  the profile of a client they have an existing relationship with. */
    ClientDetailResponse getClientDetail(Long clientProfileId);

    /** Coach discovery of clients to reach out to — mirrors CoachService.search(). */
    List<ClientDetailResponse> searchClients(String search, String gender);

    /** US-02 — applies to any role; currently just date of birth. */
    void updateBasicProfile(Long userId, com.example.fitlink.user.dto.UserDtos.UpdateBasicProfileRequest request);

    /** US-02 — client fills in optional profile fields after registration. */
    void updateClientProfile(Long userId, UpdateClientProfileRequest request);

    /** US-25a — client picks/edits fitness goals from the specialty list. */
    ClientProfileResponse updateClientFitnessGoals(Long userId,
            com.example.fitlink.user.dto.UserDtos.UpdateClientFitnessGoalsRequest request);

    /** US-10a — admin's full user list. */
    List<UserResponse> listAll();

    /** Admin toggles an account between ACTIVE and SUSPENDED. Reversible. */
    UserResponse setUserStatus(Long userId, String status);

    /** US-35a/US-35b — admin suspends with a reason and optional duration;
     *  cascades to cancel the coach's/gym's upcoming bookings with refunds. */
    UserResponse suspendUser(Long userId, com.example.fitlink.user.dto.UserDtos.SuspendUserRequest request);
}
