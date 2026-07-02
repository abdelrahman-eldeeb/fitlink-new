package com.example.fitlink.sessiontype.dto;

import java.math.BigDecimal;
import java.util.List;

public final class SessionTypeDtos {
    private SessionTypeDtos() {}

    public record SessionTypeResponse(Long id, String name, String category) {}

    /** Admin creates a new session type */
    public record CreateSessionTypeRequest(String name, String category) {}

    /** Coach or gym sets price per session type */
    public record SetPricingRequest(List<PricingEntry> entries) {
        public record PricingEntry(Long sessionTypeId, BigDecimal priceEgp) {}
    }

    public record PricingResponse(Long sessionTypeId, String sessionTypeName, BigDecimal priceEgp) {}
}
