package com.example.fitlink.sessiontype.service;

import com.example.fitlink.sessiontype.model.SessionCategory;
import com.example.fitlink.sessiontype.repository.CoachSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.GymSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.SessionTypeRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.workinghours.model.DeliveryMode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Resolves what a coach charges for a one-to-one session.
 *
 * In-person and online are priced separately, off their own SessionTypes
 * ("Individual Session" and "Online Session"). They are genuinely different
 * products — no room to hire, no travel — so one price for both would force
 * coaches to average the two.
 *
 * Shared so the two callers can't drift: client search hides coaches with no
 * individual-session price, and slot creation refuses to publish a slot in a
 * mode the coach hasn't priced.
 */
@Component
@RequiredArgsConstructor
public class SessionPricingResolver {

    private final SessionTypeRepository sessionTypeRepository;
    private final CoachSessionPricingRepository coachSessionPricingRepository;
    private final GymSessionPricingRepository gymSessionPricingRepository;

    /** The SessionType id backing a delivery mode, or null if none is configured. */
    public Long sessionTypeIdFor(DeliveryMode mode) {
        String needle = mode == DeliveryMode.ONLINE ? "online" : "individual";
        return sessionTypeRepository
                .findFirstByCategoryAndNameContainingIgnoreCase(SessionCategory.COACH, needle)
                .map(t -> t.getId())
                .orElse(null);
    }

    /** The in-person one-to-one type. Kept for client search, which filters on
     *  "offers individual sessions" regardless of delivery mode. */
    public Long sessionTypeId() {
        return sessionTypeIdFor(DeliveryMode.IN_PERSON);
    }

    /**
     * The coach's own configured price, falling back to their gym's blanket
     * price — gym-affiliated coaches don't set their own individual price, so
     * without the fallback they would look unpriced even once the gym set one.
     */
    public BigDecimal resolve(CoachProfile coach, Long sessionTypeId) {
        if (sessionTypeId == null) return null;
        return coachSessionPricingRepository
                .findByCoachIdAndSessionTypeId(coach.getId(), sessionTypeId)
                .map(p -> p.getPriceEgp())
                .or(() -> coach.getAffiliatedGym() == null ? Optional.empty()
                        : gymSessionPricingRepository.findByGymIdAndSessionTypeId(
                                coach.getAffiliatedGym().getId(), sessionTypeId)
                                .map(p -> p.getPriceEgp()))
                .orElse(null);
    }

    /** Whether this coach can currently sell a session in this mode. */
    public boolean isPricedFor(CoachProfile coach, DeliveryMode mode) {
        return resolve(coach, sessionTypeIdFor(mode)) != null;
    }

    /** Human-readable name of the price a coach is missing, for error copy. */
    public String priceLabelFor(DeliveryMode mode) {
        return mode == DeliveryMode.ONLINE ? "online-session" : "individual-session";
    }
}
