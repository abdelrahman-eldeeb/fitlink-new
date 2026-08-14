package com.example.fitlink.rating.controller;

import com.example.fitlink.rating.dto.RatingDtos.MyRatingsResponse;
import com.example.fitlink.rating.service.MyRatingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MyRatingsController {

    private final MyRatingsService myRatingsService;

    /** Lets a completed session/class/package/membership card render the stars
     *  this client already gave it, read-only, instead of a live input. */
    @GetMapping("/api/clients/{clientProfileId}/my-ratings")
    public ResponseEntity<MyRatingsResponse> myRatings(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(myRatingsService.forClient(clientProfileId));
    }
}
