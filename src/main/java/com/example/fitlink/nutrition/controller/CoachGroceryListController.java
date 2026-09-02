package com.example.fitlink.nutrition.controller;

import jakarta.validation.Valid;
import com.example.fitlink.nutrition.dto.GroceryDtos.DeclineGroceryListRequestRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListRequestResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.SaveCoachGroceryListRequest;
import com.example.fitlink.nutrition.service.CoachGroceryListService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/coaches/{coachProfileId}/grocery")
@RequiredArgsConstructor
public class CoachGroceryListController {

    private final CoachGroceryListService groceryService;

    @GetMapping("/requests")
    public ResponseEntity<List<GroceryListRequestResponse>> listRequests(
            @PathVariable Long coachProfileId,
            @RequestParam(required = false, defaultValue = "false") boolean pendingOnly) {
        return ResponseEntity.ok(groceryService.listRequests(coachProfileId, pendingOnly));
    }

    /** Everything this coach has written, or just one client's when filtered. */
    @GetMapping("/lists")
    public ResponseEntity<List<GroceryListResponse>> listLists(
            @PathVariable Long coachProfileId,
            @RequestParam(required = false) Long clientProfileId) {
        return ResponseEntity.ok(groceryService.listLists(coachProfileId, clientProfileId));
    }

    /** Write or rewrite one client-day. Fulfils that day's open request, if any. */
    @PutMapping("/lists")
    public ResponseEntity<GroceryListResponse> saveList(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody SaveCoachGroceryListRequest request) {
        return ResponseEntity.ok(groceryService.saveList(coachProfileId, request));
    }

    @PatchMapping("/requests/{requestId}/decline")
    public ResponseEntity<GroceryListRequestResponse> decline(
            @PathVariable Long coachProfileId, @PathVariable Long requestId,
            @Valid @RequestBody DeclineGroceryListRequestRequest request) {
        return ResponseEntity.ok(groceryService.decline(coachProfileId, requestId, request));
    }
}
