package com.example.fitlink.portfolio.service;

import jakarta.validation.Valid;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.portfolio.model.CoachPortfolioPhoto;
import com.example.fitlink.portfolio.repository.CoachPortfolioPhotoRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** US-42a — coach transformation-photo portfolio. */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class CoachPortfolioServiceImpl {

    private final CoachPortfolioPhotoRepository repo;
    private final CoachProfileRepository coachProfileRepository;
    private final FileStorageService files;

    @Transactional(readOnly = true)
    List<PortfolioPhotoResponse> list(Long coachProfileId) {
        return repo.findByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    @Transactional
    PortfolioPhotoResponse add(Long coachProfileId, CreatePortfolioPhotoRequest request) {
        if (!Boolean.TRUE.equals(request.consentConfirmed())) {
            throw new ConflictException("You must confirm you have the client's consent to share this photo.");
        }
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
        return toResponse(repo.save(CoachPortfolioPhoto.builder()
                .coach(coach)
                .imageFile(files.store(request.imageData(), FilePurpose.PORTFOLIO_PHOTO, coach.getUser().getId()))
                .caption(request.caption())
                .consentConfirmed(true).build()));
    }

    @Transactional
    void delete(Long coachProfileId, Long photoId) {
        CoachPortfolioPhoto photo = repo.findById(photoId)
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found: " + photoId));
        if (!photo.getCoach().getId().equals(coachProfileId))
            throw new ResourceNotFoundException("Photo does not belong to this coach.");
        // Removing a photo is how consent is withdrawn, so the bytes go too.
        files.discard(photo.getImageFile());
        repo.delete(photo);
    }

    PortfolioPhotoResponse toResponse(CoachPortfolioPhoto p) {
        return new PortfolioPhotoResponse(p.getId(), p.getCoach().getId(),
                files.urlOrInline(p.getImageFile(), p.getImageData()), p.getCaption());
    }
}

/** imageData is a signed R2 URL that expires in minutes (portfolio photos are
 *  private — see FilePurpose), or the data URL of a photo added before R2. */
record PortfolioPhotoResponse(Long id, Long coachProfileId, String imageData, String caption) {}

record CreatePortfolioPhotoRequest(String imageData, String caption, Boolean consentConfirmed) {}

@RestController
@RequestMapping("/api/coaches/{coachProfileId}/portfolio")
@RequiredArgsConstructor
class CoachPortfolioController {

    private final CoachPortfolioServiceImpl service;

    @GetMapping
    public ResponseEntity<List<PortfolioPhotoResponse>> list(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(service.list(coachProfileId));
    }

    @PostMapping
    public ResponseEntity<PortfolioPhotoResponse> add(
            @PathVariable Long coachProfileId, @Valid @RequestBody CreatePortfolioPhotoRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(coachProfileId, request));
    }

    @DeleteMapping("/{photoId}")
    public ResponseEntity<Void> delete(@PathVariable Long coachProfileId, @PathVariable Long photoId) {
        service.delete(coachProfileId, photoId);
        return ResponseEntity.noContent().build();
    }
}
