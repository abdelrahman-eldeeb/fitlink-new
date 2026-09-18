package com.example.fitlink.promo.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.promo.dto.PromoDtos.AudienceOption;
import com.example.fitlink.promo.dto.PromoDtos.CreatePromoCodeRequest;
import com.example.fitlink.promo.dto.PromoDtos.PromoCodeResponse;
import com.example.fitlink.promo.model.DiscountType;
import com.example.fitlink.promo.model.PromoCode;
import com.example.fitlink.promo.model.PromoScope;
import com.example.fitlink.promo.repository.PromoCodeRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PromoCodeServiceImpl implements PromoCodeService {

    /** Redemption clamps a discount to the price, so anything above 100% would
     *  quietly mean "free" rather than fail (HANDOFF §0.0, 2026-09-14). */
    private static final BigDecimal MAX_PERCENT = BigDecimal.valueOf(100);

    private final PromoCodeRepository promoCodeRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional
    public PromoCodeResponse create(CreatePromoCodeRequest request) {
        // Decided by the body alone, so a 400, ahead of any lookup.
        if (DiscountType.PERCENTAGE.name().equals(request.discountType())
                && request.discountValue() != null
                && request.discountValue().compareTo(MAX_PERCENT) > 0) {
            throw new BadRequestException("A percentage discount can be at most 100%.");
        }
        if (Boolean.TRUE.equals(request.unlimitedPerClient()) && request.maxPerClient() != null) {
            throw new BadRequestException("Choose a number of uses per client or no limit, not both.");
        }
        PromoScope scope = parseScope(request.scope());
        List<Long> clientIds = request.clientProfileIds() == null ? List.of()
                : request.clientProfileIds().stream().filter(Objects::nonNull).distinct().toList();
        if (scope == PromoScope.CLIENT_LIST && clientIds.isEmpty()) {
            throw new BadRequestException("Choose at least one client for this promo code.");
        }
        if (scope != PromoScope.CLIENT_LIST && !clientIds.isEmpty()) {
            throw new BadRequestException("Only a code for specific clients can list clients.");
        }
        if (promoCodeRepository.findByCodeIgnoreCase(request.code()).isPresent()) {
            throw new ConflictException("A promo code with this code already exists.");
        }

        CoachProfile coach = null;
        Gym gym = null;
        Set<ClientProfile> clients = new LinkedHashSet<>();

        switch (scope) {
            case PLATFORM -> {
                if (request.coachProfileId() != null || request.gymId() != null) {
                    throw new ConflictException("A PLATFORM-scoped code cannot target a coach or gym.");
                }
            }
            case CLIENT_LIST -> {
                if (request.coachProfileId() != null || request.gymId() != null) {
                    throw new ConflictException("A code for specific clients cannot target a coach or gym.");
                }
                for (Long id : clientIds) {
                    clients.add(clientProfileRepository.findById(id)
                            .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + id)));
                }
            }
            case COACH -> {
                if (request.coachProfileId() == null || request.gymId() != null) {
                    throw new ConflictException("A COACH-scoped code requires a coachProfileId and no gymId.");
                }
                coach = coachProfileRepository.findById(request.coachProfileId())
                        .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + request.coachProfileId()));
            }
            case GYM -> {
                if (request.gymId() == null || request.coachProfileId() != null) {
                    throw new ConflictException("A GYM-scoped code requires a gymId and no coachProfileId.");
                }
                gym = gymRepository.findById(request.gymId())
                        .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + request.gymId()));
            }
            // parseScope refuses it; here only so the switch covers the enum.
            case CLIENT -> throw new BadRequestException("Personal codes are made by the referral programme.");
        }

        PromoCode saved = promoCodeRepository.save(PromoCode.builder()
                .code(request.code().toUpperCase())
                .discountType(DiscountType.valueOf(request.discountType()))
                .discountValue(request.discountValue())
                .scope(scope)
                .coach(coach)
                .gym(gym)
                .allowedClients(clients)
                .expiresAt(request.expiresAt())
                // The admin's choice (owner decision 2026-09-18), including no
                // limit; omitted, the phase_ap default of once per client.
                .maxPerClient(Boolean.TRUE.equals(request.unlimitedPerClient()) ? null
                        : request.maxPerClient() != null ? request.maxPerClient() : 1)
                .build());

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PromoCodeResponse> listAll() {
        return promoCodeRepository.findAllOrderByCreatedAtDesc().stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public PromoCodeResponse toggleActive(Long promoCodeId) {
        PromoCode promoCode = promoCodeRepository.findById(promoCodeId)
                .orElseThrow(() -> new ResourceNotFoundException("Promo code not found: " + promoCodeId));
        promoCode.setIsActive(!promoCode.getIsActive());
        return toResponse(promoCodeRepository.save(promoCode));
    }

    @Override
    @Transactional
    public PromoCodeResponse updateMaxPerClient(Long promoCodeId, Integer maxPerClient, boolean unlimited) {
        // Decided by the body alone, so a 400 ahead of the lookup. Null means
        // "no limit" only when the admin said so: an empty body is a mistake.
        if (unlimited == (maxPerClient != null)) {
            throw new BadRequestException(unlimited
                    ? "Choose a number of uses per client or no limit, not both."
                    : "Enter how many times each client may use this code, or choose no limit.");
        }
        PromoCode promoCode = promoCodeRepository.findById(promoCodeId)
                .orElseThrow(() -> new ResourceNotFoundException("Promo code not found: " + promoCodeId));
        promoCode.setMaxPerClient(maxPerClient);
        return toResponse(promoCodeRepository.save(promoCode));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AudienceOption> searchAudience(String type, String query) {
        String pattern = "%" + (query == null ? "" : query.trim().toLowerCase()) + "%";
        PageRequest firstTwenty = PageRequest.of(0, 20);
        return switch (type == null ? "" : type) {
            case "CLIENT" -> promoCodeRepository.searchClientOptions(pattern, firstTwenty);
            case "COACH" -> promoCodeRepository.searchCoachOptions(pattern, firstTwenty);
            case "GYM" -> promoCodeRepository.searchGymOptions(pattern, firstTwenty);
            default -> throw new BadRequestException("Search CLIENT, COACH or GYM.");
        };
    }

    /** The scopes an admin may choose. An unknown name was a 500 (valueOf). */
    private static PromoScope parseScope(String name) {
        PromoScope scope;
        try {
            scope = PromoScope.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Choose who the code is for: PLATFORM, CLIENT_LIST, COACH or GYM.");
        }
        if (scope == PromoScope.CLIENT) {
            throw new BadRequestException("Personal codes are made by the referral programme, not here.");
        }
        return scope;
    }

    private PromoCodeResponse toResponse(PromoCode p) {
        List<ClientProfile> listed = List.copyOf(p.getAllowedClients());
        return new PromoCodeResponse(
                p.getId(),
                p.getCode(),
                p.getDiscountType().name(),
                p.getDiscountValue(),
                p.getScope().name(),
                p.getCoach() != null ? p.getCoach().getId() : null,
                p.getCoach() != null ? p.getCoach().getUser().getFullName() : null,
                p.getGym() != null ? p.getGym().getId() : null,
                p.getGym() != null ? p.getGym().getBusinessName() : null,
                p.getExpiresAt(),
                p.getIsActive(),
                p.getCreatedAt(),
                p.getMaxPerClient(),
                listed.stream().map(ClientProfile::getId).toList(),
                listed.stream().map(c -> c.getUser().getFullName()).toList(),
                p.getOwnerClientProfile() != null ? p.getOwnerClientProfile().getUser().getFullName() : null
        );
    }
}
