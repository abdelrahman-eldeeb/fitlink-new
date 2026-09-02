package com.example.fitlink.specialty.controller;

import jakarta.validation.Valid;
import com.example.fitlink.specialty.dto.SpecialtyDtos.CreateSpecialtyRequest;
import com.example.fitlink.specialty.dto.SpecialtyDtos.UpdateSpecialtyRequest;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.service.SpecialtyService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class SpecialtyController {

    private final SpecialtyService specialtyService;

    @GetMapping("/api/specialties")
    public ResponseEntity<List<Specialty>> listActive() {
        return ResponseEntity.ok(specialtyService.listActive());
    }

    /** US-24 — admin's full list, including deactivated entries. */
    @GetMapping("/api/admin/specialties")
    public ResponseEntity<List<Specialty>> listAll() {
        return ResponseEntity.ok(specialtyService.listAll());
    }

    @PostMapping("/api/admin/specialties")
    public ResponseEntity<Specialty> create(@Valid @RequestBody CreateSpecialtyRequest request) {
        return ResponseEntity.ok(specialtyService.create(request));
    }

    @PatchMapping("/api/admin/specialties/{specialtyId}")
    public ResponseEntity<Specialty> update(
            @PathVariable Long specialtyId, @Valid @RequestBody UpdateSpecialtyRequest request) {
        return ResponseEntity.ok(specialtyService.update(specialtyId, request));
    }
}
