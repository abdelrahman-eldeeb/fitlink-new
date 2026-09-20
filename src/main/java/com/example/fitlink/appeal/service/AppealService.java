package com.example.fitlink.appeal.service;

import com.example.fitlink.appeal.dto.AppealDtos.AdminAppealResponse;
import com.example.fitlink.appeal.dto.AppealDtos.AppealResponse;
import com.example.fitlink.appeal.dto.AppealDtos.RespondAppealRequest;
import com.example.fitlink.appeal.dto.AppealDtos.SubmitAppealRequest;

import java.util.List;

/**
 * Suspension appeals (US-36; owner decision 2026-09-20): a suspended client,
 * coach or gym appeals the reason they were suspended, and an admin reinstates
 * or rejects. The account side takes the caller's own id only — it is reached
 * from the suspended session's short allowlist, which names no ids.
 */
public interface AppealService {

    /** Fails unless the account is suspended now and has no appeal open. */
    AppealResponse submit(Long userId, SubmitAppealRequest request);

    /** Every appeal the account has sent, newest first. */
    List<AppealResponse> listForUser(Long userId);

    /** The admin queue: open appeals, oldest first, each with the account's earlier ones. */
    List<AdminAppealResponse> listPending();

    /**
     * One-shot. APPROVED reinstates through UserService.setUserStatus("ACTIVE"),
     * the same path as enabling the account from the user list; REJECTED needs a
     * reply. The account is notified either way.
     */
    AppealResponse respond(Long appealId, RespondAppealRequest request);
}
