package com.example.fitlink.gym.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.model.GymArea;
import com.example.fitlink.gym.repository.GymAreaRepository;
import com.example.fitlink.gym.repository.GymRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** US-28a/US-28b - 360 degree gym tour areas. */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class GymAreaServiceImpl {

    private final GymAreaRepository repo;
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
                .gym(gym).areaName(req.areaName()).panoramaImage(req.panoramaImage())
                .orderIndex(nextIndex).build()));
    }

    @Transactional
    void delete(Long gymId, Long areaId) {
        GymArea area = repo.findById(areaId)
                .orElseThrow(() -> new ResourceNotFoundException("Tour area not found: " + areaId));
        if (!area.getGym().getId().equals(gymId))
            throw new ResourceNotFoundException("Tour area does not belong to this gym.");
        repo.delete(area);
    }

    GymAreaResponse toResponse(GymArea a) {
        return new GymAreaResponse(a.getId(), a.getGym().getId(), a.getAreaName(),
                a.getPanoramaImage(), a.getOrderIndex());
    }
}

record GymAreaResponse(
        Long id, Long gymId, String areaName,
        String panoramaImage,   // full data URL
        Integer orderIndex
) {}

record CreateGymAreaRequest(String areaName, String panoramaImage) {}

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
            @PathVariable Long gymId, @RequestBody CreateGymAreaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(gymId, request));
    }

    @DeleteMapping("/{areaId}")
    public ResponseEntity<Void> delete(@PathVariable Long gymId, @PathVariable Long areaId) {
        service.delete(gymId, areaId);
        return ResponseEntity.noContent().build();
    }
}
