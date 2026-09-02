package com.example.fitlink.pkg.service;

import jakarta.validation.Valid;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.pkg.model.SessionCountOption;
import com.example.fitlink.pkg.repository.SessionCountOptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Comparator;
import java.util.List;

/** Admin-editable list of session-count package options (Explore "Refine"
 *  package search) - same shape/lifecycle as the Specialty admin list. */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class SessionCountOptionServiceImpl {

    private final SessionCountOptionRepository repo;

    @Transactional(readOnly = true)
    List<SessionCountOption> listActive() {
        return repo.findByIsActiveTrueOrderBySessionCountAsc();
    }

    @Transactional(readOnly = true)
    List<SessionCountOption> listAll() {
        return repo.findAll().stream()
                .sorted(Comparator.comparing(SessionCountOption::getSessionCount))
                .toList();
    }

    @Transactional
    SessionCountOption create(CreateSessionCountOptionRequest request) {
        if (request.sessionCount() == null || request.sessionCount() <= 0) {
            throw new BadRequestException("Session count must be a positive number.");
        }
        if (repo.existsBySessionCount(request.sessionCount())) {
            throw new ConflictException("A session-count option of " + request.sessionCount() + " already exists.");
        }
        return repo.save(SessionCountOption.builder()
                .sessionCount(request.sessionCount()).isActive(true).build());
    }

    @Transactional
    SessionCountOption update(Long id, UpdateSessionCountOptionRequest request) {
        SessionCountOption option = repo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Session-count option not found: " + id));
        if (request.sessionCount() != null) {
            if (request.sessionCount() <= 0) {
                throw new BadRequestException("Session count must be a positive number.");
            }
            option.setSessionCount(request.sessionCount());
        }
        if (request.isActive() != null) {
            option.setIsActive(request.isActive());
        }
        return repo.save(option);
    }
}

record CreateSessionCountOptionRequest(Integer sessionCount) {}

record UpdateSessionCountOptionRequest(Integer sessionCount, Boolean isActive) {}

@RestController
@RequiredArgsConstructor
class SessionCountOptionController {

    private final SessionCountOptionServiceImpl service;

    @GetMapping("/api/session-count-options")
    public ResponseEntity<List<SessionCountOption>> listActive() {
        return ResponseEntity.ok(service.listActive());
    }

    @GetMapping("/api/admin/session-count-options")
    public ResponseEntity<List<SessionCountOption>> listAll() {
        return ResponseEntity.ok(service.listAll());
    }

    @PostMapping("/api/admin/session-count-options")
    public ResponseEntity<SessionCountOption> create(@Valid @RequestBody CreateSessionCountOptionRequest request) {
        return ResponseEntity.ok(service.create(request));
    }

    @PatchMapping("/api/admin/session-count-options/{id}")
    public ResponseEntity<SessionCountOption> update(
            @PathVariable Long id, @Valid @RequestBody UpdateSessionCountOptionRequest request) {
        return ResponseEntity.ok(service.update(id, request));
    }
}
