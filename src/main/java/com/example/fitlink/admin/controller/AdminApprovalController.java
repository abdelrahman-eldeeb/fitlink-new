package com.example.fitlink.admin.controller;

import jakarta.validation.Valid;
import com.example.fitlink.admin.dto.AdminDtos.RejectRequest;
import com.example.fitlink.admin.service.AdminApprovalService;
import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminApprovalController {

    private final AdminApprovalService adminApprovalService;
    private final UserService userService;

    /** US-10a — "view all registered users" half of the story; the other
     *  half (approve/reject) is the endpoints below. */
    @GetMapping("/users")
    public ResponseEntity<List<UserResponse>> listAllUsers() {
        return ResponseEntity.ok(userService.listAll());
    }

    /** Admin reactivates a suspended account (or would flip to SUSPENDED with
     *  no reason - in practice the frontend only ever sends ACTIVE here now,
     *  since suspending goes through the endpoint below instead). */
    @PatchMapping("/users/{userId}/status")
    public ResponseEntity<UserResponse> setUserStatus(
            @PathVariable Long userId,
            @Valid @RequestBody com.example.fitlink.user.dto.UserDtos.SetUserStatusRequest request) {
        return ResponseEntity.ok(userService.setUserStatus(userId, request.status()));
    }

    /** US-35a/US-35b — admin suspends with a stated reason, temporarily
     *  (durationDays) or permanently (durationDays = null); cascades to
     *  cancel+refund the account's upcoming bookings/classes. */
    @PatchMapping("/users/{userId}/suspend")
    public ResponseEntity<UserResponse> suspendUser(
            @PathVariable Long userId,
            @Valid @RequestBody com.example.fitlink.user.dto.UserDtos.SuspendUserRequest request) {
        return ResponseEntity.ok(userService.suspendUser(userId, request));
    }

    /** US-10a */
    @GetMapping("/coaches/pending")
    public ResponseEntity<List<CoachProfileResponse>> listPendingCoaches() {
        return ResponseEntity.ok(adminApprovalService.listPendingCoaches());
    }

    /** Admin-only by route (RolePolicy /api/admin/**). Read on demand for the
     *  coach being reviewed — kept out of every coach response, the pending
     *  list included. no-store: the number must not sit in a browser cache. */
    @GetMapping("/coaches/{coachProfileId}/national-id")
    public ResponseEntity<com.example.fitlink.admin.dto.AdminDtos.CoachNationalIdResponse> coachNationalId(
            @PathVariable Long coachProfileId,
            @org.springframework.security.core.annotation.AuthenticationPrincipal
            com.example.fitlink.auth.model.AuthenticatedUser me) {
        return ResponseEntity.ok()
                .cacheControl(org.springframework.http.CacheControl.noStore())
                .body(adminApprovalService.revealCoachNationalId(coachProfileId, me.userId()));
    }

    @PatchMapping("/coaches/{coachProfileId}/approve")
    public ResponseEntity<CoachProfileResponse> approveCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(adminApprovalService.approveCoach(coachProfileId));
    }

    @PatchMapping("/coaches/{coachProfileId}/reject")
    public ResponseEntity<CoachProfileResponse> rejectCoach(
            @PathVariable Long coachProfileId, @Valid @RequestBody RejectRequest request) {
        return ResponseEntity.ok(adminApprovalService.rejectCoach(coachProfileId, request));
    }

    /** Records the verbally-agreed gym/coach booking revenue split. */
    @PatchMapping("/coaches/{coachProfileId}/gym-revenue-share")
    public ResponseEntity<CoachProfileResponse> setGymRevenueShare(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody com.example.fitlink.admin.dto.AdminDtos.SetGymRevenueShareRequest request) {
        return ResponseEntity.ok(adminApprovalService.setGymRevenueShare(coachProfileId, request));
    }

    @GetMapping("/gyms/pending")
    public ResponseEntity<List<GymResponse>> listPendingGyms() {
        return ResponseEntity.ok(adminApprovalService.listPendingGyms());
    }

    @PatchMapping("/gyms/{gymId}/approve")
    public ResponseEntity<GymResponse> approveGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(adminApprovalService.approveGym(gymId));
    }

    @PatchMapping("/gyms/{gymId}/reject")
    public ResponseEntity<GymResponse> rejectGym(
            @PathVariable Long gymId, @Valid @RequestBody RejectRequest request) {
        return ResponseEntity.ok(adminApprovalService.rejectGym(gymId, request));
    }
}
