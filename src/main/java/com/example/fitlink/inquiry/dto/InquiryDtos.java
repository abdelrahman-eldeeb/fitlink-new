package com.example.fitlink.inquiry.dto;

public final class InquiryDtos {
    private InquiryDtos() {}

    public record SendInquiryRequest(
            Long clientProfileId,
            String message
    ) {}

    public record InquiryResponse(
            Long id,
            Long coachProfileId,
            String coachName,
            Long clientProfileId,
            String clientFullName,
            String message,
            String status,
            String sentAt
    ) {}

    public record RespondInquiryRequest(String decision) {} // ACCEPTED or DECLINED
}
