package com.example.fitlink.penalty.service;

import com.example.fitlink.penalty.dto.PenaltyAppealDtos.PenaltyAppealResponse;
import com.example.fitlink.penalty.dto.PenaltyAppealDtos.RespondPenaltyAppealRequest;
import com.example.fitlink.penalty.dto.PenaltyAppealDtos.SubmitPenaltyAppealRequest;

import java.util.List;

/** US-65. */
public interface PenaltyAppealService {

    PenaltyAppealResponse submit(Long penaltyChargeId, SubmitPenaltyAppealRequest request);

    List<PenaltyAppealResponse> listForCharge(Long penaltyChargeId);

    List<PenaltyAppealResponse> listPending();

    PenaltyAppealResponse respond(Long appealId, RespondPenaltyAppealRequest request);
}
