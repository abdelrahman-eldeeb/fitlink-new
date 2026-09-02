package com.example.fitlink.user.controller;

import jakarta.validation.Valid;
import com.example.fitlink.user.dto.UserDtos.ClientProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateClientFitnessGoalsRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateClientProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    // @PathVariable pulls {userId} out of the URL, e.g. GET /api/users/42
    // calls this with userId = 42.
    @GetMapping("/{userId}")
    public ResponseEntity<UserResponse> getUser(@PathVariable Long userId) {
        return ResponseEntity.ok(userService.getUser(userId));
    }

    /** The missing piece: every client-side feature (booking, payment,
     *  workout, health) needs clientProfileId, which registration never
     *  returned. Call this once right after registerClient to get it. */
    @GetMapping("/{userId}/client-profile")
    public ResponseEntity<ClientProfileResponse> getClientProfile(@PathVariable Long userId) {
        return ResponseEntity.ok(userService.getClientProfile(userId));
    }

    /** US-02 — any role can set/update their date of birth. PATCH (not PUT)
     *  because we're updating one field, not replacing the whole resource. */
    @PatchMapping("/{userId}/profile")
    public ResponseEntity<Void> updateBasicProfile(
            @PathVariable Long userId,
            @Valid @RequestBody com.example.fitlink.user.dto.UserDtos.UpdateBasicProfileRequest request) {
        userService.updateBasicProfile(userId, request);
        // 204 No Content: the update succeeded but there's nothing meaningful
        // to send back in the response body.
        return ResponseEntity.noContent().build();
    }

    /** US-02 — client completes optional profile fields after registration. */
    @PatchMapping("/{userId}/client-profile")
    public ResponseEntity<Void> updateClientProfile(
            @PathVariable Long userId,
            @Valid @RequestBody UpdateClientProfileRequest request) {
        userService.updateClientProfile(userId, request);
        return ResponseEntity.noContent().build();
    }

    /** US-25a — client picks/edits fitness goals from the specialty list. */
    @PutMapping("/{userId}/client-profile/fitness-goals")
    public ResponseEntity<ClientProfileResponse> updateClientFitnessGoals(
            @PathVariable Long userId,
            @Valid @RequestBody UpdateClientFitnessGoalsRequest request) {
        return ResponseEntity.ok(userService.updateClientFitnessGoals(userId, request));
    }
}
