package com.example.fitlink.specialty.dto;

public final class SpecialtyDtos {
    private SpecialtyDtos() {}

    public record CreateSpecialtyRequest(String name) {}

    /** PATCH /api/admin/specialties/{id} — either field may be omitted (null)
     *  to leave it unchanged; send both to rename and (de)activate at once. */
    public record UpdateSpecialtyRequest(String name, Boolean isActive) {}
}
