package com.example.fitlink.inquiry.controller;

import jakarta.validation.Valid;
import com.example.fitlink.inquiry.dto.InquiryDtos.*;
import com.example.fitlink.inquiry.service.CoachInquiryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class CoachInquiryController {

    private final CoachInquiryService inquiryService;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    /**
     * The path names the coach <em>sending</em> the inquiry, and the body names
     * the prospective client being written to.
     *
     * <p>This had the two the wrong way round: it pinned the recipient to the
     * session with {@code requireOwnClientProfile}, on the reading that a
     * client sends the first inquiry. The entity says the opposite — "a coach
     * reaching out to a prospective client (mirrors GymInvitation, but coach →
     * client)" — and so does the notification the service sends, which tells
     * the client to open Inquiries and reply. The effect of getting it backwards
     * was not a loose check but a dead endpoint: a client passed the route rule
     * and was then refused by OwnershipGuard's coachProfileId check, and a coach
     * never passed the route rule at all.
     *
     * <p>The sender is pinned here; the recipient deliberately is not, because
     * reaching someone you have no relationship with is the entire feature. The
     * service still refuses a client who has blocked inquiries, or one who has
     * already trained with this coach.
     */
    @PostMapping("/api/coaches/{coachProfileId}/inquiries")
    public ResponseEntity<InquiryResponse> send(@PathVariable Long coachProfileId,
                                                 @Valid @RequestBody SendInquiryRequest req) {
        Long sender = sessionOwnership.requireOwnCoachProfile(coachProfileId);
        return ResponseEntity.ok(inquiryService.send(sender, req));
    }

    @GetMapping("/api/coaches/{coachProfileId}/inquiries")
    public ResponseEntity<List<InquiryResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(inquiryService.listForCoach(coachProfileId));
    }

    @GetMapping("/api/clients/{clientProfileId}/inquiries")
    public ResponseEntity<List<InquiryResponse>> listForClient(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(inquiryService.listForClient(clientProfileId));
    }

    /** Answered by the client it was sent to — OwnershipGuard's
     *  inquiryAnswerableBy is the check, as it is for a gym's invitation. */
    @PatchMapping("/api/inquiries/{inquiryId}/respond")
    public ResponseEntity<InquiryResponse> respond(@PathVariable Long inquiryId,
                                                    @Valid @RequestBody RespondInquiryRequest req) {
        return ResponseEntity.ok(inquiryService.respond(inquiryId, req));
    }
}
