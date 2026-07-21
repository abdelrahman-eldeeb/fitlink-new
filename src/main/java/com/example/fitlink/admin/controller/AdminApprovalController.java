package com.example.fitlink.admin.controller;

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

    /** Admin suspends/reactivates an account. Reversible - just flips status. */
    @PatchMapping("/users/{userId}/status")
    public ResponseEntity<UserResponse> setUserStatus(
            @PathVariable Long userId,
            @RequestBody com.example.fitlink.user.dto.UserDtos.SetUserStatusRequest request) {
        return ResponseEntity.ok(userService.setUserStatus(userId, request.status()));
    }

    /** US-10a */
    @GetMapping("/coaches/pending")
    public ResponseEntity<List<CoachProfileResponse>> listPendingCoaches() {
        return ResponseEntity.ok(adminApprovalService.listPendingCoaches());
    }

    @PatchMapping("/coaches/{coachProfileId}/approve")
    public ResponseEntity<CoachProfileResponse> approveCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(adminApprovalService.approveCoach(coachProfileId));
    }

    @PatchMapping("/coaches/{coachProfileId}/reject")
    public ResponseEntity<CoachProfileResponse> rejectCoach(
            @PathVariable Long coachProfileId, @RequestBody RejectRequest request) {
        return ResponseEntity.ok(adminApprovalService.rejectCoach(coachProfileId, request));
    }

    /** Records the verbally-agreed gym/coach booking revenue split. */
    @PatchMapping("/coaches/{coachProfileId}/gym-revenue-share")
    public ResponseEntity<CoachProfileResponse> setGymRevenueShare(
            @PathVariable Long coachProfileId,
            @RequestBody com.example.fitlink.admin.dto.AdminDtos.SetGymRevenueShareRequest request) {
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
            @PathVariable Long gymId, @RequestBody RejectRequest request) {
        return ResponseEntity.ok(adminApprovalService.rejectGym(gymId, request));
    }
}
