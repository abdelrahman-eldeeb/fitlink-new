package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.DisputeResponse;
import com.example.fitlink.admin.dto.AdminDtos.RaiseDisputeRequest;
import com.example.fitlink.admin.dto.AdminDtos.ResolveDisputeRequest;

import java.util.List;

public interface DisputeService {

    DisputeResponse raise(RaiseDisputeRequest request);

    /** US-10c — admin resolves fairly, optionally triggering a refund flag. */
    DisputeResponse resolve(Long disputeId, ResolveDisputeRequest request);

    List<DisputeResponse> listOpen();

    /** Client polls this to find out if their dispute was resolved. */
    DisputeResponse getByBookingId(Long bookingId);
}
