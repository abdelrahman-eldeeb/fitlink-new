package com.example.fitlink.gym.controller;

import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.gym.dto.GymDtos.RegisterGymRequest;
import com.example.fitlink.gym.service.GymService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/gyms")
@RequiredArgsConstructor
public class GymController {

    private final GymService gymService;

    /** US-01c */
    @PostMapping("/register")
    public ResponseEntity<GymResponse> registerGym(@RequestBody RegisterGymRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gymService.registerGym(request));
    }

    @GetMapping("/{gymId}")
    public ResponseEntity<GymResponse> getGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymService.getGym(gymId));
    }

    /** US-03a */
    @GetMapping("/search")
    public ResponseEntity<List<GymResponse>> searchByCity(@RequestParam String city) {
        return ResponseEntity.ok(gymService.searchByCity(city));
    }
}
