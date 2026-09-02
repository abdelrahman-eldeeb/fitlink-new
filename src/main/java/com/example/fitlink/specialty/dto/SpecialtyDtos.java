package com.example.fitlink.specialty.dto;

import jakarta.validation.constraints.*;

public final class SpecialtyDtos {
    private SpecialtyDtos() {}

    /** Mirrors "specialty name is required" in SpecialtyServiceImpl; the
     *  length matches the column. */
    public record CreateSpecialtyRequest(@NotBlank @Size(max = 100) String name) {}

    /** PATCH /api/admin/specialties/{id} — either field may be omitted (null)
     *  to leave it unchanged; send both to rename and (de)activate at once. */
    public record UpdateSpecialtyRequest(@Size(max = 100) String name, Boolean isActive) {}
}
