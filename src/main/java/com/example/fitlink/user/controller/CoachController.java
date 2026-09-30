package com.example.fitlink.user.controller;

import com.example.fitlink.common.geo.LocationRequest;
import com.example.fitlink.common.geo.NearbyQuery;
import jakarta.validation.Valid;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;
import com.example.fitlink.user.service.CoachService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/coaches")
@RequiredArgsConstructor
public class CoachController {

    private final CoachService coachService;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    @GetMapping("/{coachProfileId}")
    public ResponseEntity<CoachProfileResponse> getById(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachService.getByCoachProfileId(coachProfileId));
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<CoachProfileResponse> getByUserId(@PathVariable Long userId) {
        return ResponseEntity.ok(coachService.getByUserId(userId));
    }

    /**
     * Client discovery — case-insensitive prefix match on name; city is an
     * independent Refine filter, not folded into the free-text search.
     * All params are optional; omit them to return every approved coach.
     */
    @GetMapping("/search")
    public ResponseEntity<List<CoachProfileResponse>> search(
            @RequestParam(required = false, defaultValue = "") String search,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Long specialtyId,
            @RequestParam(required = false, defaultValue = "false") boolean onlineOnly,
            @RequestParam(required = false) BigDecimal minRating,
            @RequestParam(required = false, defaultValue = "false") boolean availableOnly,
            // The client's current position — search input only, never stored.
            // See NearbyQuery for what radiusKm and sort=distance do.
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) Double radiusKm,
            @RequestParam(required = false) String sort) {
        return ResponseEntity.ok(coachService.search(search, city, specialtyId, onlineOnly, minRating, availableOnly,
                NearbyQuery.of(latitude, longitude, radiusKm, sort)));
    }

    /** US-26a/US-26b — recommended coaches for a client, ranked by fitness-goal
     *  overlap + same city, then nudged closer/farther by every other Refine
     *  criterion (rating, availability, text search, specialty, online-only,
     *  and the selected package's duration/session-count + price range, or
     *  the individual-session price range) so the whole list is ordered
     *  closest-to-farthest match rather than hard-filtered. */
    @GetMapping("/recommended")
    public ResponseEntity<List<CoachProfileResponse>> recommend(
            // Read-only, but the list is shaped by this client's city, history
            // and preferences, so another id returned a profile of them.
            @RequestParam(required = false) Long clientProfileId,
            @RequestParam(required = false) BigDecimal minRating,
            @RequestParam(required = false) Boolean availableOnly,
            @RequestParam(required = false, defaultValue = "") String search,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Long specialtyId,
            @RequestParam(required = false) Boolean onlineOnly,
            @RequestParam(required = false) String packageType,
            @RequestParam(required = false) Integer packageValue,
            @RequestParam(required = false) BigDecimal packageMinPrice,
            @RequestParam(required = false) BigDecimal packageMaxPrice,
            // The client's current position — search input only, never stored.
            // See NearbyQuery for what radiusKm and sort=distance do.
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) Double radiusKm,
            @RequestParam(required = false) String sort) {
        return ResponseEntity.ok(coachService.recommend(
                sessionOwnership.requireOwnClientProfile(clientProfileId), minRating, availableOnly,
                search, city, specialtyId, onlineOnly, packageType, packageValue, packageMinPrice, packageMaxPrice,
                NearbyQuery.of(latitude, longitude, radiusKm, sort)));
    }

    @PutMapping("/{coachProfileId}/specialties")
    public ResponseEntity<CoachProfileResponse> updateSpecialties(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody UpdateCoachSpecialtiesRequest request) {
        return ResponseEntity.ok(coachService.updateSpecialties(coachProfileId, request));
    }

    @PutMapping("/{coachProfileId}/profile")
    public ResponseEntity<CoachProfileResponse> updateProfile(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody UpdateCoachProfileRequest request) {
        return ResponseEntity.ok(coachService.updateProfile(coachProfileId, request));
    }

    /** The coach's own fixed location. Owner-only like every coach write
     *  (RolePolicy "/api/coaches/**" COACH + OwnershipGuard on {coachProfileId}). */
    @PutMapping("/{coachProfileId}/location")
    public ResponseEntity<CoachProfileResponse> updateLocation(
            @PathVariable Long coachProfileId,
            @RequestBody LocationRequest request) {
        return ResponseEntity.ok(coachService.updateLocation(coachProfileId, request));
    }

    @PatchMapping("/{coachProfileId}/acknowledge-rejection")
    public ResponseEntity<CoachProfileResponse> acknowledgeRejection(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachService.acknowledgeRejection(coachProfileId));
    }
}
