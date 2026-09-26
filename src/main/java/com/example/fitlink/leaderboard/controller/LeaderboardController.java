package com.example.fitlink.leaderboard.controller;

import com.example.fitlink.leaderboard.dto.LeaderboardDtos.LeaderboardsResponse;
import com.example.fitlink.leaderboard.service.LeaderboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Explore leaderboards (phase_bx): top coaches and top gyms, already ranked.
 * Takes no parameters — the ranking, the cut to ten and the on/off switch are
 * all decided here, never by the caller.
 */
@RestController
@RequestMapping("/api/explore")
@RequiredArgsConstructor
public class LeaderboardController {

    private final LeaderboardService leaderboardService;

    @GetMapping("/leaderboards")
    public ResponseEntity<LeaderboardsResponse> leaderboards() {
        return ResponseEntity.ok(leaderboardService.current());
    }
}
