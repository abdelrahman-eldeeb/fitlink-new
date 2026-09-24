package com.example.fitlink.health.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.repository.AccessLinkRepository;
import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.health.dto.HealthDtos.HealthNoteResponse;
import com.example.fitlink.health.service.HealthNoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * A client's injury and medical notes, reached through one booking (FL-17).
 *
 * <p>Since the owner's decision of 2026-09-18 only a COMPLETED booking makes a
 * coach one of the client's providers, so {@code /api/clients/{id}/health/notes}
 * is closed to a coach whose first session has not happened yet. The plan
 * editor still has to warn that coach about a bad knee before they build the
 * session around squats — US-25b — so the notes are offered here instead,
 * scoped to the booking: its own coach, while it is not cancelled. Nothing
 * else about the client comes with them.
 */
@RestController
@RequiredArgsConstructor
public class BookingHealthNotesController {

    private final HealthNoteService healthNoteService;
    private final BookingRepository bookingRepository;
    private final AccessLinkRepository accessLinkRepository;
    private final SessionOwnership sessionOwnership;

    @GetMapping("/api/bookings/{bookingId}/health-notes")
    public ResponseEntity<List<HealthNoteResponse>> listForBooking(@PathVariable Long bookingId) {
        AuthenticatedUser me = sessionOwnership.current();
        // OwnershipGuard has already let the booking's gym through (it can see
        // the booking); this is the stricter test. 404 either way, as there.
        if (!me.isAdmin() && accessLinkRepository.bookingHealthNotesReadableBy(bookingId, me.userId()) == 0) {
            throw new ResourceNotFoundException("Not found.");
        }
        // An external booking (phase_bq) has no FitLink client, so no notes.
        Long clientProfileId = bookingRepository.findById(bookingId)
                .filter(b -> !b.isExternal())
                .orElseThrow(() -> new ResourceNotFoundException("Not found."))
                .getClient().getId();
        return ResponseEntity.ok(healthNoteService.listForClient(clientProfileId));
    }
}
