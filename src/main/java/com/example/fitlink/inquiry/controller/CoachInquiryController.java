package com.example.fitlink.inquiry.controller;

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

    @PostMapping("/api/coaches/{coachProfileId}/inquiries")
    public ResponseEntity<InquiryResponse> send(@PathVariable Long coachProfileId,
                                                 @RequestBody SendInquiryRequest req) {
        return ResponseEntity.ok(inquiryService.send(coachProfileId, req));
    }

    @GetMapping("/api/coaches/{coachProfileId}/inquiries")
    public ResponseEntity<List<InquiryResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(inquiryService.listForCoach(coachProfileId));
    }

    @GetMapping("/api/clients/{clientProfileId}/inquiries")
    public ResponseEntity<List<InquiryResponse>> listForClient(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(inquiryService.listForClient(clientProfileId));
    }

    @PatchMapping("/api/inquiries/{inquiryId}/respond")
    public ResponseEntity<InquiryResponse> respond(@PathVariable Long inquiryId,
                                                    @RequestBody RespondInquiryRequest req) {
        return ResponseEntity.ok(inquiryService.respond(inquiryId, req));
    }
}
