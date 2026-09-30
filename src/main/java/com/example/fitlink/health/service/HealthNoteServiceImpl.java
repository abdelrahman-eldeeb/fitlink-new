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
import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.model.StoredFile;
import com.example.fitlink.file.service.FileStorageService;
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
    private final FileStorageService files;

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
                .pdfFile(storePdf(request.pdfAttachment(), client))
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

    /**
     * The screen sends the PDF as bare base64 rather than a data URL. It was
     * stored exactly as sent — no size cap, no check that it was a PDF at all.
     * It now goes through the same validation as every other upload.
     */
    private StoredFile storePdf(String pdfAttachment, ClientProfile client) {
        if (pdfAttachment == null || pdfAttachment.isBlank()) return null;
        String dataUrl = pdfAttachment.startsWith("data:")
                ? pdfAttachment
                : "data:application/pdf;base64," + pdfAttachment;
        return files.store(dataUrl, FilePurpose.HEALTH_NOTE_PDF, client.getUser().getId());
    }

    private HealthNoteResponse toResponse(HealthNote note) {
        boolean hasPdf = note.getPdfFile() != null || note.getPdfAttachment() != null;
        return new HealthNoteResponse(
                note.getId(), note.getNoteType().name(), note.getDescription(),
                files.urlOrInline(note.getPdfFile(), note.getPdfAttachment()),
                hasPdf ? note.getPdfStatus() : null,
                note.getPdfRejection(),
                note.getRecordedAt());
    }
}
