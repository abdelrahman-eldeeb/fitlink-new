package com.example.fitlink.sessiontype.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.sessiontype.dto.SessionTypeDtos.*;
import com.example.fitlink.sessiontype.model.*;
import com.example.fitlink.sessiontype.repository.*;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SessionTypeServiceImpl implements SessionTypeService {

    private final SessionTypeRepository sessionTypeRepo;
    private final CoachSessionPricingRepository coachPricingRepo;
    private final GymSessionPricingRepository gymPricingRepo;
    private final CoachProfileRepository coachProfileRepo;
    private final GymRepository gymRepo;

    @Override
    @Transactional(readOnly = true)
    public List<SessionTypeResponse> listByCategory(String category) {
        if (category == null || category.isBlank()) {
            return sessionTypeRepo.findByIsActiveTrue().stream().map(this::toResp).toList();
        }
        var cat = SessionCategory.valueOf(category.toUpperCase());
        return sessionTypeRepo.findByCategoryAndIsActiveTrue(cat).stream().map(this::toResp).toList();
    }

    @Override
    @Transactional
    public SessionTypeResponse create(CreateSessionTypeRequest req) {
        var st = sessionTypeRepo.save(SessionType.builder()
                .name(req.name())
                .category(SessionCategory.valueOf(req.category().toUpperCase()))
                .isActive(true)
                .build());
        return toResp(st);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PricingResponse> getCoachPricing(Long coachProfileId) {
        var coach = coachProfileRepo.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
        boolean gymAffiliated = coach.getAffiliatedGym() != null;

        List<PricingResponse> prices = new ArrayList<>(coachPricingRepo.findByCoachId(coachProfileId).stream()
                .filter(p -> !(gymAffiliated && isIndividualSessionType(p.getSessionType())))
                .map(this::toPricingResp).toList());

        // Gym-affiliated coaches don't set their own in-person price — the
        // gym's blanket price for its affiliated coaches applies instead.
        if (gymAffiliated) {
            sessionTypeRepo.findFirstByCategoryAndNameContainingIgnoreCase(SessionCategory.COACH, "individual")
                    .flatMap(st -> gymPricingRepo.findByGymIdAndSessionTypeId(coach.getAffiliatedGym().getId(), st.getId()))
                    .ifPresent(gymPrice -> prices.add(new PricingResponse(
                            gymPrice.getSessionType().getId(), gymPrice.getSessionType().getName(), gymPrice.getPriceEgp())));
        }
        return prices;
    }

    @Override
    @Transactional
    public List<PricingResponse> setCoachPricing(Long coachProfileId, SetPricingRequest req) {
        var coach = coachProfileRepo.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
        boolean gymAffiliated = coach.getAffiliatedGym() != null;
        coachPricingRepo.deleteByCoachId(coachProfileId);
        List<PricingResponse> saved = new ArrayList<>();
        for (var e : req.entries()) {
            var st = sessionTypeRepo.findById(e.sessionTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Session type not found: " + e.sessionTypeId()));
            // Gym-affiliated coaches don't set their own in-person price — the gym does.
            if (gymAffiliated && isIndividualSessionType(st)) continue;
            var row = coachPricingRepo.save(CoachSessionPricing.builder()
                    .coach(coach).sessionType(st).priceEgp(e.priceEgp()).build());
            saved.add(toPricingResp(row));
        }
        return saved;
    }

    private boolean isIndividualSessionType(SessionType st) {
        return st.getName().toLowerCase().contains("individual");
    }

    @Override
    @Transactional(readOnly = true)
    public List<PricingResponse> getGymPricing(Long gymId) {
        return gymPricingRepo.findByGymId(gymId).stream().map(p ->
                new PricingResponse(p.getSessionType().getId(), p.getSessionType().getName(), p.getPriceEgp())
        ).toList();
    }

    @Override
    @Transactional
    public List<PricingResponse> setGymPricing(Long gymId, SetPricingRequest req) {
        var gym = gymRepo.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
        gymPricingRepo.deleteByGymId(gymId);
        return req.entries().stream().map(e -> {
            var st = sessionTypeRepo.findById(e.sessionTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Session type not found: " + e.sessionTypeId()));
            var saved = gymPricingRepo.save(GymSessionPricing.builder()
                    .gym(gym).sessionType(st).priceEgp(e.priceEgp()).build());
            return new PricingResponse(st.getId(), st.getName(), saved.getPriceEgp());
        }).toList();
    }

    private SessionTypeResponse toResp(SessionType st) {
        return new SessionTypeResponse(st.getId(), st.getName(), st.getCategory().name());
    }

    private PricingResponse toPricingResp(CoachSessionPricing p) {
        return new PricingResponse(p.getSessionType().getId(), p.getSessionType().getName(), p.getPriceEgp());
    }
}
