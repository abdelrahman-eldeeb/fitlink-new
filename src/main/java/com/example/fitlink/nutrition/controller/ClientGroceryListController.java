package com.example.fitlink.nutrition.controller;

import com.example.fitlink.nutrition.dto.GroceryDtos.CreateGroceryListRequestRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryDayResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListRequestResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.ReuseGroceryListRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.SaveOwnGroceryListRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.SetItemPurchasedRequest;
import com.example.fitlink.nutrition.service.ClientGroceryListService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/clients/{clientProfileId}/grocery")
@RequiredArgsConstructor
public class ClientGroceryListController {

    private final ClientGroceryListService groceryService;

    /** Every day the client has a list for. The screen splits these into
     *  upcoming / completed / unused on the bucket field. */
    @GetMapping("/lists")
    public ResponseEntity<List<GroceryListResponse>> listLists(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(groceryService.listLists(clientProfileId));
    }

    /** One chosen day — the date-first flow's read. */
    @GetMapping("/days/{listDate}")
    public ResponseEntity<GroceryDayResponse> getDay(
            @PathVariable Long clientProfileId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate listDate) {
        return ResponseEntity.ok(groceryService.getDay(clientProfileId, listDate));
    }

    /** Client's own list for that day, created or replaced. */
    @PutMapping("/days/{listDate}/list")
    public ResponseEntity<GroceryListResponse> saveOwnList(
            @PathVariable Long clientProfileId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate listDate,
            @RequestBody SaveOwnGroceryListRequest request) {
        return ResponseEntity.ok(groceryService.saveOwnList(clientProfileId, listDate, request));
    }

    /** Tick one item off in the shop. The only write that also lands on a list
     *  the client's coach wrote — what they bought is theirs to report. */
    @PatchMapping("/lists/{listId}/items/{itemId}/purchased")
    public ResponseEntity<GroceryListResponse> setItemPurchased(
            @PathVariable Long clientProfileId, @PathVariable Long listId,
            @PathVariable Long itemId, @RequestBody SetItemPurchasedRequest request) {
        return ResponseEntity.ok(groceryService.setItemPurchased(
                clientProfileId, listId, itemId, Boolean.TRUE.equals(request.purchased())));
    }

    @PatchMapping("/lists/{listId}/complete")
    public ResponseEntity<GroceryListResponse> markCompleted(
            @PathVariable Long clientProfileId, @PathVariable Long listId) {
        return ResponseEntity.ok(groceryService.markCompleted(clientProfileId, listId));
    }

    @DeleteMapping("/lists/{listId}")
    public ResponseEntity<Void> deleteOwnList(
            @PathVariable Long clientProfileId, @PathVariable Long listId) {
        groceryService.deleteOwnList(clientProfileId, listId);
        return ResponseEntity.noContent().build();
    }

    /** Copy a list onto a free day — the weekly shop, and what keeps an unused
     *  day from meaning the list is lost. */
    @PostMapping("/lists/{listId}/reuse")
    public ResponseEntity<GroceryListResponse> reuse(
            @PathVariable Long clientProfileId, @PathVariable Long listId,
            @RequestBody ReuseGroceryListRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(groceryService.reuse(clientProfileId, listId, request));
    }

    @GetMapping("/requests")
    public ResponseEntity<List<GroceryListRequestResponse>> listRequests(
            @PathVariable Long clientProfileId) {
        return ResponseEntity.ok(groceryService.listRequests(clientProfileId));
    }

    @PostMapping("/requests")
    public ResponseEntity<GroceryListRequestResponse> requestCoachList(
            @PathVariable Long clientProfileId,
            @RequestBody CreateGroceryListRequestRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(groceryService.requestCoachList(clientProfileId, request));
    }

    @DeleteMapping("/requests/{requestId}")
    public ResponseEntity<Void> cancelRequest(
            @PathVariable Long clientProfileId, @PathVariable Long requestId) {
        groceryService.cancelRequest(clientProfileId, requestId);
        return ResponseEntity.noContent().build();
    }
}
