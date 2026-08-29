package com.example.fitlink.nutrition.service;

import com.example.fitlink.nutrition.dto.GroceryDtos.CreateGroceryListRequestRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryDayResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListRequestResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.ReuseGroceryListRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.SaveOwnGroceryListRequest;

import java.time.LocalDate;
import java.util.List;

public interface ClientGroceryListService {

    /** Every day the client has a list for, newest first. The caller splits
     *  these into upcoming/completed/unused on the bucket field. */
    List<GroceryListResponse> listLists(Long clientProfileId);

    /** Everything one chosen day holds, plus whether a coach list can be asked
     *  for on it. The date-first flow's single read. */
    GroceryDayResponse getDay(Long clientProfileId, LocalDate listDate);

    /** Tick one item off, or untick it — the one write that also works on a
     *  list the client's coach wrote. */
    GroceryListResponse setItemPurchased(Long clientProfileId, Long listId, Long itemId,
                                         boolean purchased);

    /** Mark the shopping done. Unlike a diet plan this may be done ahead of the
     *  day, because shopping early is shopping. */
    GroceryListResponse markCompleted(Long clientProfileId, Long listId);

    List<GroceryListRequestResponse> listRequests(Long clientProfileId);

    GroceryListRequestResponse requestCoachList(Long clientProfileId,
                                                CreateGroceryListRequestRequest request);

    void cancelRequest(Long clientProfileId, Long requestId);
}
