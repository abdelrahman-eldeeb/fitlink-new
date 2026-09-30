package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachProfileRequest;
import com.example.fitlink.user.dto.UserDtos.SetCoachSessionShareRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;

import com.example.fitlink.common.geo.LocationRequest;
import com.example.fitlink.common.geo.NearbyQuery;

import java.math.BigDecimal;
import java.util.List;

public interface CoachService {
    CoachProfileResponse getByCoachProfileId(Long coachProfileId);
    CoachProfileResponse getByUserId(Long userId);
    List<CoachProfileResponse> search(String search, String city, Long specialtyId, boolean onlineOnly,
            BigDecimal minRating, boolean availableOnly, NearbyQuery nearby);
    List<CoachProfileResponse> listByGym(Long gymId);
    CoachProfileResponse updateSpecialties(Long coachProfileId, UpdateCoachSpecialtiesRequest request);
    CoachProfileResponse updateProfile(Long coachProfileId, UpdateCoachProfileRequest request);
    CoachProfileResponse acknowledgeRejection(Long coachProfileId);
    CoachProfileResponse removeFromGym(Long gymId, Long coachProfileId);

    /** Gym sets what one of its affiliated coaches keeps per session. */
    CoachProfileResponse setSessionShare(Long gymId, Long coachProfileId, SetCoachSessionShareRequest request);

    /** US-26a/US-26b — approved coaches ranked by fitness-goal overlap + same
     *  city as the client, plus proximity to every other Refine criterion
     *  (rating, availability, name/city text, specialty, online-only, and
     *  the selected package: duration/session-count value and its price
     *  range, or the individual-session price range) so results are ordered
     *  closest-to-farthest instead of hard-filtered in/out. packageType is
     *  one of "TIME_BASED" | "SESSION_COUNT" | "INDIVIDUAL_SESSION" | null;
     *  packageMinPrice/packageMaxPrice only apply once packageType is set. */
    List<CoachProfileResponse> recommend(Long clientProfileId, BigDecimal minRating,
            Boolean availableOnly, String search, String city, Long specialtyId, Boolean onlineOnly,
            String packageType, Integer packageValue,
            BigDecimal packageMinPrice, BigDecimal packageMaxPrice, NearbyQuery nearby);

    /** The coach's own fixed location — the pin on their profile. */
    CoachProfileResponse updateLocation(Long coachProfileId, LocationRequest request);
}
