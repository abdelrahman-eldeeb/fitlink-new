package com.example.fitlink.specialty.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.specialty.dto.SpecialtyDtos.CreateSpecialtyRequest;
import com.example.fitlink.specialty.dto.SpecialtyDtos.UpdateSpecialtyRequest;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SpecialtyServiceImpl implements SpecialtyService {

    private final SpecialtyRepository specialtyRepository;

    @Override
    @Transactional(readOnly = true)
    public List<Specialty> listActive() {
        return specialtyRepository.findByIsActiveTrue();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Specialty> listAll() {
        return specialtyRepository.findAll().stream()
                .sorted(Comparator.comparing(Specialty::getName))
                .toList();
    }

    @Override
    @Transactional
    public Specialty create(CreateSpecialtyRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw new BadRequestException("Specialty name is required.");
        }
        if (specialtyRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("A specialty named \"" + name + "\" already exists.");
        }
        return specialtyRepository.save(Specialty.builder().name(name).isActive(true).build());
    }

    @Override
    @Transactional
    public Specialty update(Long specialtyId, UpdateSpecialtyRequest request) {
        Specialty specialty = specialtyRepository.findById(specialtyId)
                .orElseThrow(() -> new ResourceNotFoundException("Specialty not found: " + specialtyId));
        if (request.name() != null) {
            String name = request.name().trim();
            if (name.isEmpty()) {
                throw new BadRequestException("Specialty name is required.");
            }
            specialty.setName(name);
        }
        if (request.isActive() != null) {
            specialty.setIsActive(request.isActive());
        }
        return specialtyRepository.save(specialty);
    }
}
