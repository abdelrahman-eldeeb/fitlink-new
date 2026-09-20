package com.example.fitlink.schedule.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.schedule.dto.NoCoachCancellationDtos.CancelledClassResponse;
import com.example.fitlink.schedule.dto.NoCoachCancellationDtos.ParticipantRefundResponse;
import com.example.fitlink.schedule.dto.NoCoachCancellationDtos.RefundAllResponse;
import com.example.fitlink.schedule.service.ClassNoCoachRefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin's "Classes cancelled for no coach" (phase_bl). Under
 * {@code /api/admin/**}, so ADMIN by route rule in SecurityConfig. Whether a
 * place may be refunded is ClassNoCoachRefundService's decision, made again on
 * the locked payment row at every press.
 */
@RestController
@RequestMapping("/api/admin/classes/no-coach-cancellations")
@RequiredArgsConstructor
public class ClassNoCoachAdminController {

    private final ClassNoCoachRefundService refundService;

    @GetMapping
    public ResponseEntity<List<CancelledClassResponse>> queue() {
        return ResponseEntity.ok(refundService.queue());
    }

    @PostMapping("/registrations/{registrationId}/refund")
    public ResponseEntity<ParticipantRefundResponse> refundOne(@PathVariable Long registrationId,
                                                               @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(refundService.refundOne(registrationId, me.userId()));
    }

    @PostMapping("/{classScheduleId}/refund-all")
    public ResponseEntity<RefundAllResponse> refundAll(@PathVariable Long classScheduleId,
                                                       @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(refundService.refundAll(classScheduleId, me.userId()));
    }
}
