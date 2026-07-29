package com.example.fitlink.appeal.service;

import com.example.fitlink.appeal.dto.AppealDtos.AppealResponse;
import com.example.fitlink.appeal.dto.AppealDtos.RespondAppealRequest;
import com.example.fitlink.appeal.dto.AppealDtos.SubmitAppealRequest;

import java.util.List;
import java.util.Optional;

public interface AppealService {

    /** US-36 — a suspended user submits an appeal; fails if they already have
     *  one pending, or if their account isn't currently suspended. */
    AppealResponse submit(Long userId, SubmitAppealRequest request);

    /** The suspended user checks whether their latest appeal was decided yet. */
    Optional<AppealResponse> getLatestForUser(Long userId);

    List<AppealResponse> listPending();

    /** Approving reactivates the account (mirrors UserService.setUserStatus("ACTIVE")). */
    AppealResponse respond(Long appealId, RespondAppealRequest request);
}
