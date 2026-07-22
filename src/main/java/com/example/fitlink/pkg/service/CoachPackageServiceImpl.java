package com.example.fitlink.pkg.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CreateCoachPackageRequest;
import com.example.fitlink.pkg.model.CoachPackage;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.pkg.repository.CoachPackageRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CoachPackageServiceImpl implements CoachPackageService {

    private final CoachPackageRepository coachPackageRepository;
    private final CoachProfileRepository coachProfileRepository;

    @Override
    @Transactional
    public CoachPackageResponse create(Long coachProfileId, CreateCoachPackageRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        PackageType type = PackageType.valueOf(request.packageType());
        if (type == PackageType.SESSION_COUNT && request.sessionCount() == null) {
            throw new ConflictException("Session count is required for a session-count package.");
        }
        if (type == PackageType.TIME_BASED && request.durationDays() == null) {
            throw new ConflictException("Duration in days is required for a time-based package.");
        }

        CoachPackage saved = coachPackageRepository.save(CoachPackage.builder()
                .coach(coach)
                .name(request.name())
                .packageType(type)
                .sessionCount(type == PackageType.SESSION_COUNT ? request.sessionCount() : null)
                .durationDays(type == PackageType.TIME_BASED ? request.durationDays() : null)
                .price(request.price())
                .build());

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachPackageResponse> listForCoach(Long coachProfileId) {
        return coachPackageRepository.findByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public CoachPackageResponse deactivate(Long packageId) {
        CoachPackage pkg = coachPackageRepository.findById(packageId)
                .orElseThrow(() -> new ResourceNotFoundException("Package not found: " + packageId));
        pkg.setIsActive(false);
        return toResponse(coachPackageRepository.save(pkg));
    }

    private CoachPackageResponse toResponse(CoachPackage p) {
        return new CoachPackageResponse(
                p.getId(),
                p.getCoach().getId(),
                p.getName(),
                p.getPackageType().name(),
                p.getSessionCount(),
                p.getDurationDays(),
                p.getPrice(),
                p.getIsActive()
        );
    }
}
