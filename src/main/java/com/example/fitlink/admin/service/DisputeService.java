package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.DisputeResponse;
import com.example.fitlink.admin.dto.AdminDtos.RaiseDisputeRequest;
import com.example.fitlink.admin.dto.AdminDtos.ResolveDisputeRequest;

import java.util.List;

public interface DisputeService {

    DisputeResponse raise(RaiseDisputeRequest request);

    /** US-33b — same as raise(), but for a class-registration (gym) dispute;
     *  also counts as a report toward the gym manager's auto-suspend threshold. */
    DisputeResponse raiseForClass(Long classRegistrationId, RaiseDisputeRequest request);

    /** A package is a coach's product, so its dispute counts against the coach
     *  exactly as a session dispute does. */
    DisputeResponse raiseForPackage(Long clientPackageId, RaiseDisputeRequest request);

    /** A membership is a gym's product, so its dispute counts against the gym
     *  manager exactly as a class dispute does. */
    DisputeResponse raiseForMembership(Long clientMembershipId, RaiseDisputeRequest request);

    /** US-10c — admin resolves fairly, optionally triggering a refund flag. */
    DisputeResponse resolve(Long disputeId, ResolveDisputeRequest request);

    List<DisputeResponse> listOpen();

    /** Client polls this to find out if their dispute was resolved. */
    DisputeResponse getByBookingId(Long bookingId);

    /** Credits the refund amount to the client's balance; only valid once, on a refunded dispute. */
    DisputeResponse redeem(Long disputeId);
}
