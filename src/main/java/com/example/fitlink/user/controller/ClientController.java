package com.example.fitlink.user.controller;

import com.example.fitlink.user.dto.UserDtos.ClientDetailResponse;
import com.example.fitlink.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ClientController {

    private final UserService userService;

    /** Read-only client profile for a coach/gym who already has a
     *  relationship with this client (e.g. a booking) - looked up by
     *  clientProfileId, mirroring GET /api/coaches/{coachProfileId}. */
    @GetMapping("/api/clients/{clientProfileId}")
    public ResponseEntity<ClientDetailResponse> getClientDetail(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(userService.getClientDetail(clientProfileId));
    }
}
