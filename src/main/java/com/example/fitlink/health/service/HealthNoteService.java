package com.example.fitlink.health.service;

import com.example.fitlink.health.dto.HealthDtos.AddHealthNoteRequest;
import com.example.fitlink.health.dto.HealthDtos.HealthNoteResponse;

import java.util.List;

public interface HealthNoteService {

    /** US-09a — noteType is INJURY or MEDICAL. */
    HealthNoteResponse addNote(Long clientProfileId, AddHealthNoteRequest request);

    List<HealthNoteResponse> listForClient(Long clientProfileId);
}
