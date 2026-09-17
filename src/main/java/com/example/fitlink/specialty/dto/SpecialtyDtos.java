package com.example.fitlink.specialty.dto;

import jakarta.validation.constraints.*;

public final class SpecialtyDtos {
    private SpecialtyDtos() {}

    /** Mirrors "specialty name is required" in SpecialtyServiceImpl; the
     *  length matches the column. */
    public record CreateSpecialtyRequest(
            @NotBlank(message = "Specialty name is required.")
            @Size(max = 100, message = "A specialty name can be at most 100 characters.") String name) {}

    /** PATCH /api/admin/specialties/{id} — either field may be omitted (null)
     *  to leave it unchanged; send both to rename and (de)activate at once. */
    public record UpdateSpecialtyRequest(
            @Size(max = 100, message = "A specialty name can be at most 100 characters.") String name,
            Boolean isActive) {}
}
