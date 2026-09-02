package com.example.fitlink.gym.service;

import jakarta.validation.Valid;
import com.example.fitlink.common.validation.StoredUrlPolicy;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.model.GymArea;
import com.example.fitlink.gym.model.GymAreaLink;
import com.example.fitlink.gym.model.TourDirection;
import com.example.fitlink.gym.repository.GymAreaLinkRepository;
import com.example.fitlink.gym.repository.GymAreaRepository;
import com.example.fitlink.gym.repository.GymRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** US-28a/US-28b - 360 degree gym tour areas, plus directional links between
 *  them (walk right/forward/etc. from one area straight into the next). */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class GymAreaServiceImpl {

    private final GymAreaRepository repo;
    private final GymAreaLinkRepository linkRepo;
    private final GymRepository gymRepository;

    @Transactional(readOnly = true)
    List<GymAreaResponse> list(Long gymId) {
        return repo.findByGymIdOrderByOrderIndexAscIdAsc(gymId).stream().map(this::toResponse).toList();
    }

    @Transactional
    GymAreaResponse add(Long gymId, CreateGymAreaRequest req) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
        int nextIndex = repo.countByGymId(gymId);
        return toResponse(repo.save(GymArea.builder()
                .gym(gym).areaName(req.areaName()).panoramaImage(validatedPanorama(req.panoramaImage()))
                .orderIndex(nextIndex).build()));
    }

    @Transactional
    void delete(Long gymId, Long areaId) {
        GymArea area = requireOwnedArea(gymId, areaId);
        repo.delete(area); // gym_area_links rows referencing it (either side) cascade at the DB level
    }

    @Transactional
    GymAreaLinkResponse addLink(Long gymId, Long areaId, CreateGymAreaLinkRequest req) {
        GymArea from = requireOwnedArea(gymId, areaId);
        GymArea to = requireOwnedArea(gymId, req.toAreaId());
        if (from.getId().equals(to.getId()))
            throw new ConflictException("An area can't link to itself.");
        linkRepo.findByFromAreaIdAndDirection(from.getId(), req.direction()).ifPresent(existing -> {
            throw new ConflictException("This area already has a " + req.direction() + " link. Remove it first.");
        });
        GymAreaLink saved = linkRepo.save(GymAreaLink.builder()
                .fromArea(from).toArea(to).direction(req.direction()).build());
        return toLinkResponse(saved);
    }

    @Transactional
    void deleteLink(Long gymId, Long areaId, Long linkId) {
        requireOwnedArea(gymId, areaId);
        GymAreaLink link = linkRepo.findById(linkId)
                .orElseThrow(() -> new ResourceNotFoundException("Tour link not found: " + linkId));
        if (!link.getFromArea().getId().equals(areaId))
            throw new ResourceNotFoundException("Tour link does not belong to this area.");
        linkRepo.delete(link);
    }

    private GymArea requireOwnedArea(Long gymId, Long areaId) {
        GymArea area = repo.findById(areaId)
                .orElseThrow(() -> new ResourceNotFoundException("Tour area not found: " + areaId));
        if (!area.getGym().getId().equals(gymId))
            throw new ResourceNotFoundException("Tour area does not belong to this gym.");
        return area;
    }

    GymAreaResponse toResponse(GymArea a) {
        List<GymAreaLinkResponse> links = linkRepo.findByFromAreaId(a.getId()).stream()
                .map(this::toLinkResponse).toList();
        return new GymAreaResponse(a.getId(), a.getGym().getId(), a.getAreaName(),
                a.getPanoramaImage(), a.getOrderIndex(), links);
    }

    private GymAreaLinkResponse toLinkResponse(GymAreaLink l) {
        return new GymAreaLinkResponse(l.getId(), l.getDirection(), l.getToArea().getId(), l.getToArea().getAreaName());
    }

    /**
     * A 360 panorama is rendered inside the tour viewer, which is the most
     * script-adjacent place a stored URL ends up. See FILE_SECURITY.md.
     */
    private static String validatedPanorama(String url) {
        StoredUrlPolicy.validate(url, "Panorama image URL");
        return url;
    }
}

record GymAreaResponse(
        Long id, Long gymId, String areaName,
        String panoramaImage,   // full data URL
        Integer orderIndex,
        List<GymAreaLinkResponse> links
) {}

record CreateGymAreaRequest(String areaName, String panoramaImage) {}

record GymAreaLinkResponse(Long id, TourDirection direction, Long toAreaId, String toAreaName) {}

record CreateGymAreaLinkRequest(Long toAreaId, TourDirection direction) {}

@RestController
@RequestMapping("/api/gyms/{gymId}/areas")
@RequiredArgsConstructor
class GymAreaController {

    private final GymAreaServiceImpl service;

    @GetMapping
    public ResponseEntity<List<GymAreaResponse>> list(@PathVariable Long gymId) {
        return ResponseEntity.ok(service.list(gymId));
    }

    @PostMapping
    public ResponseEntity<GymAreaResponse> add(
            @PathVariable Long gymId, @Valid @RequestBody CreateGymAreaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(gymId, request));
    }

    @DeleteMapping("/{areaId}")
    public ResponseEntity<Void> delete(@PathVariable Long gymId, @PathVariable Long areaId) {
        service.delete(gymId, areaId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{areaId}/links")
    public ResponseEntity<GymAreaLinkResponse> addLink(
            @PathVariable Long gymId, @PathVariable Long areaId, @Valid @RequestBody CreateGymAreaLinkRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addLink(gymId, areaId, request));
    }

    @DeleteMapping("/{areaId}/links/{linkId}")
    public ResponseEntity<Void> deleteLink(
            @PathVariable Long gymId, @PathVariable Long areaId, @PathVariable Long linkId) {
        service.deleteLink(gymId, areaId, linkId);
        return ResponseEntity.noContent().build();
    }
}
