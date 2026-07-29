package com.example.fitlink.specialty.service;

import com.example.fitlink.specialty.dto.SpecialtyDtos.CreateSpecialtyRequest;
import com.example.fitlink.specialty.dto.SpecialtyDtos.UpdateSpecialtyRequest;
import com.example.fitlink.specialty.model.Specialty;

import java.util.List;

public interface SpecialtyService {

    List<Specialty> listActive();

    /** US-24 — admin sees the full list, including deactivated entries. */
    List<Specialty> listAll();

    Specialty create(CreateSpecialtyRequest request);

    Specialty update(Long specialtyId, UpdateSpecialtyRequest request);
}
