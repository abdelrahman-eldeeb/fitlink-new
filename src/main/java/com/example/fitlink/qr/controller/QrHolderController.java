package com.example.fitlink.qr.controller;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.qr.dto.QrDtos.MyQrResponse;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrImageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** The holder's own credentials — listing them, refreshing an entry pass, and
 *  fetching the image. Nothing here ever returns a token as text. */
@RestController
@RequiredArgsConstructor
public class QrHolderController {

    private final QrCredentialRepository credentialRepository;
    private final QrCredentialService credentialService;
    private final QrImageService imageService;
    private final ClientMembershipRepository membershipRepository;

    /** Everything currently live for this user, newest first. */
    @GetMapping("/api/users/{userId}/qr")
    @Transactional(readOnly = true)
    public ResponseEntity<List<MyQrResponse>> mine(@PathVariable Long userId) {
        return ResponseEntity.ok(credentialRepository.findBySubjectUserId(userId).stream()
                .filter(QrCredential::isLive)
                .map(c -> toResponse(c, userId))
                .toList());
    }

    /**
     * A fresh gym-entry pass.
     *
     * <p>Called every time the client opens their membership card, not once at
     * purchase. Each call revokes the previous pass, so the only one that works
     * is the one currently on screen — a screenshot is stale as soon as the
     * client's own app refreshes, which is the whole reason entry passes rotate
     * rather than being one code valid for a month.
     */
    @PostMapping("/api/users/{userId}/memberships/{membershipId}/entry-pass")
    @Transactional
    public ResponseEntity<MyQrResponse> entryPass(@PathVariable Long userId,
                                                  @PathVariable Long membershipId) {
        ClientMembership membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found: " + membershipId));

        // The {userId} in the path is already pinned to the session by
        // OwnershipGuard, so reaching here means the caller IS that user. This
        // check is the second half: that the membership is also theirs.
        if (!membership.getClient().getUser().getId().equals(userId)) {
            throw new ConflictException("This membership does not belong to you.");
        }
        if (membership.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ConflictException("This membership has expired.");
        }
        if (Boolean.FALSE.equals(membership.getMembershipTier().getIsActive())) {
            throw new ConflictException("This membership tier is no longer available.");
        }

        var issued = credentialService.issueMembershipEntry(membership);
        return ResponseEntity.ok(toResponse(issued.credential(), userId));
    }

    /**
     * The image.
     *
     * <p>The token is decrypted, drawn and discarded inside this call — it is
     * never serialised into JSON, so there is no copy of a live credential
     * sitting in page memory for injected script to read.
     *
     * <p>{@code no-store} matters more than usual here: a cached QR is a
     * credential written to disk on a shared device, and a proxy that keeps one
     * is a credential handed to whoever asks next.
     */
    @GetMapping(value = "/api/users/{userId}/qr/{publicId}/image", produces = MediaType.IMAGE_PNG_VALUE)
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> image(@PathVariable Long userId,
                                        @PathVariable UUID publicId,
                                        @RequestParam(required = false) Integer size) {
        QrCredential credential = credentialRepository.findByPublicId(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("No QR credential"));
        if (!credential.getSubject().getId().equals(userId)) {
            // Same message as "not found": whether a credential belongs to
            // somebody else is not a fact this endpoint gives away.
            throw new ResourceNotFoundException("No QR credential");
        }
        if (!credential.isLive()) {
            throw new ConflictException("This QR code is no longer valid. Refresh to get a new one.");
        }
        byte[] png = imageService.pngFor(credentialService.rawTokenFor(credential), size);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore().mustRevalidate())
                .header("Pragma", "no-cache")
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
    }

    private MyQrResponse toResponse(QrCredential c, Long userId) {
        long remaining = Math.max(0, ChronoUnit.SECONDS.between(LocalDateTime.now(), c.getExpiresAt()));
        return new MyQrResponse(
                c.getPublicId().toString(),
                c.getPurpose().name(),
                c.getSettlementMode().name(),
                c.getStatus().name(),
                c.getExpiresAt().toString(),
                remaining,
                "/api/users/" + userId + "/qr/" + c.getPublicId() + "/image",
                subjectLabel(c));
    }

    /** What the credential is for, in words, so the client's app can label the
     *  card without another round trip. */
    static String subjectLabel(QrCredential c) {
        return switch (c.getPurpose()) {
            case SESSION -> "Session on " + c.getBooking().getAvailabilitySlot().getSlotDate();
            case CLASS   -> c.getClassRegistration().getClassSchedule().getClassName();
            case PACKAGE -> c.getClientPackage().getCoachPackage().getName();
            case MEMBERSHIP -> c.getClientMembership().getMembershipTier().getName()
                    + " · " + c.getClientMembership().getGym().getBusinessName();
        };
    }
}
