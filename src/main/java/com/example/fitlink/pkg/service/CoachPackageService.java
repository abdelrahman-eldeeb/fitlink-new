package com.example.fitlink.pkg.service;

import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CreateCoachPackageRequest;

import java.util.List;

public interface CoachPackageService {

    /** US-16a — coach defines a package offering. */
    CoachPackageResponse create(Long coachProfileId, CreateCoachPackageRequest request);

    List<CoachPackageResponse> listForCoach(Long coachProfileId);

    /** Soft-delete — never hard-deleted, matches the app's lifecycle convention. */
    CoachPackageResponse deactivate(Long packageId);
}
