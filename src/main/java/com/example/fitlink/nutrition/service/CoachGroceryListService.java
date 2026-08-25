package com.example.fitlink.nutrition.service;

import com.example.fitlink.nutrition.dto.GroceryDtos.DeclineGroceryListRequestRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListRequestResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.SaveCoachGroceryListRequest;

import java.util.List;

public interface CoachGroceryListService {

    List<GroceryListRequestResponse> listRequests(Long coachProfileId, boolean pendingOnly);

    /** Everything this coach has written, or just one client's when filtered. */
    List<GroceryListResponse> listLists(Long coachProfileId, Long clientProfileId);

    /** Write or rewrite one client-day. Fulfils that day's open request, if any. */
    GroceryListResponse saveList(Long coachProfileId, SaveCoachGroceryListRequest request);

    GroceryListRequestResponse decline(Long coachProfileId, Long requestId,
                                       DeclineGroceryListRequestRequest request);
}
