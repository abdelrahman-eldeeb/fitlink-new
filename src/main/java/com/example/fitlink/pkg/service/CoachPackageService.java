package com.example.fitlink.pkg.service;

import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CreateCoachPackageRequest;

import java.util.List;

public interface CoachPackageService {

    /** US-16a — coach defines a package offering. Independent coaches may create
     *  either kind; gym-affiliated coaches may only create online packages here. */
    CoachPackageResponse create(Long coachProfileId, CreateCoachPackageRequest request);

    /** Gym places an in-person package on behalf of one of its affiliated coaches. */
    CoachPackageResponse createForGymCoach(Long gymId, Long coachProfileId, CreateCoachPackageRequest request);

    List<CoachPackageResponse> listForCoach(Long coachProfileId);

    /** All active in-person ("gym-use") packages from a gym's affiliated coaches, combined. */
    List<CoachPackageResponse> listGymUsePackages(Long gymId);

    /** Soft-delete — never hard-deleted, matches the app's lifecycle convention. */
    CoachPackageResponse deactivate(Long packageId);

    /** Put a retired package back on sale. Deactivating is how a coach pauses
     *  an offer, so it has to be reversible. */
    CoachPackageResponse reactivate(Long packageId);

    /** Removes the package for good. Only possible while nobody has bought it —
     *  deactivate is the way to retire one that has already sold. */
    void delete(Long packageId);
}
