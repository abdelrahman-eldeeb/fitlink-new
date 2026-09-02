package com.example.fitlink.invitation.controller;

import jakarta.validation.Valid;
import com.example.fitlink.invitation.dto.InvitationDtos.*;
import com.example.fitlink.invitation.service.GymInvitationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class GymInvitationController {

    private final GymInvitationService invitationService;

    @PostMapping("/api/gyms/{gymId}/invitations")
    public ResponseEntity<InvitationResponse> send(@PathVariable Long gymId,
                                                    @Valid @RequestBody SendInvitationRequest req) {
        return ResponseEntity.ok(invitationService.send(gymId, req));
    }

    @GetMapping("/api/gyms/{gymId}/invitations")
    public ResponseEntity<List<InvitationResponse>> listForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(invitationService.listForGym(gymId));
    }

    @GetMapping("/api/coaches/{coachProfileId}/invitations")
    public ResponseEntity<List<InvitationResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(invitationService.listForCoach(coachProfileId));
    }

    @PatchMapping("/api/invitations/{invitationId}/respond")
    public ResponseEntity<InvitationResponse> respond(@PathVariable Long invitationId,
                                                       @Valid @RequestBody RespondInvitationRequest req) {
        return ResponseEntity.ok(invitationService.respond(invitationId, req));
    }
}
