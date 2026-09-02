package com.example.fitlink.health.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.health.dto.HealthDtos.AddHealthNoteRequest;
import com.example.fitlink.health.dto.HealthDtos.HealthNoteResponse;
import com.example.fitlink.health.model.HealthNote;
import com.example.fitlink.health.model.NoteType;
import com.example.fitlink.health.repository.HealthNoteRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
/** US-09a - one feature covering both injury notes and general medical
 *  notes (allergies, chronic conditions, medications), distinguished by
 *  the noteType field rather than being two separate entities/endpoints. */
public class HealthNoteServiceImpl implements HealthNoteService {

    private final HealthNoteRepository healthNoteRepository;
    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional
    public HealthNoteResponse addNote(Long clientProfileId, AddHealthNoteRequest request) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found: " + clientProfileId));

        NoteType noteType;
        try {
            noteType = NoteType.valueOf(request.noteType());
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("noteType must be INJURY or MEDICAL.");
        }

        HealthNote note = healthNoteRepository.save(HealthNote.builder()
                .client(client)
                .noteType(noteType)
                .description(request.description())
                .pdfAttachment(request.pdfAttachment())
                .build());

        return toResponse(note);
    }

    @Override
    @Transactional(readOnly = true)
    public List<HealthNoteResponse> listForClient(Long clientProfileId) {
        return healthNoteRepository.findByClientIdOrderByRecordedAtDesc(clientProfileId).stream()
                .map(this::toResponse)
                .toList();
    }

    private HealthNoteResponse toResponse(HealthNote note) {
        return new HealthNoteResponse(
                note.getId(), note.getNoteType().name(), note.getDescription(),
                note.getPdfAttachment(),
                note.getPdfAttachment() != null ? note.getPdfStatus() : null,
                note.getPdfRejection(),
                note.getRecordedAt());
    }
}
