package com.example.fitlink.fitness.controller;

import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.fitness.dto.FitnessDtos.RunDetail;
import com.example.fitlink.fitness.dto.FitnessDtos.RunPage;
import com.example.fitlink.fitness.dto.FitnessDtos.RunPeriod;
import com.example.fitlink.fitness.dto.FitnessDtos.RunStats;
import com.example.fitlink.fitness.service.RunRange;
import com.example.fitlink.fitness.service.RunService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * My Runs (Client Profile → My Progress → My Runs), read from FitLink's own
 * copy. CLIENT only (RolePolicy {@code /api/fitness/**}); the owner is always
 * the session's user — {@code userId}, where accepted, must equal it
 * ({@code requireOwnUserId}) — and a run id is looked up together with that
 * owner, so another client's run answers 404.
 */
@RestController
@RequestMapping("/api/fitness/runs")
@RequiredArgsConstructor
public class RunController {

    private static final int MAX_WEEKS = 52;
    private static final int MAX_MONTHS = 36;

    private final RunService runService;
    private final SessionOwnership sessionOwnership;

    /** Newest first, paged. {@code range}: week, month, 30d or all (default). */
    @GetMapping
    public ResponseEntity<RunPage> list(@RequestParam(required = false) Long userId,
                                        @RequestParam(required = false) String range,
                                        @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(runService.list(sessionOwnership.requireOwnUserId(userId),
                RunRange.parse(range), page, size));
    }

    @GetMapping("/stats")
    public ResponseEntity<RunStats> stats(@RequestParam(required = false) Long userId,
                                          @RequestParam(required = false) String range) {
        return ResponseEntity.ok(runService.stats(sessionOwnership.requireOwnUserId(userId), RunRange.parse(range)));
    }

    @GetMapping("/weekly")
    public ResponseEntity<List<RunPeriod>> weekly(@RequestParam(required = false) Long userId,
                                                  @RequestParam(required = false) Integer weeks) {
        int n = weeks == null ? 8 : Math.clamp(weeks, 1, MAX_WEEKS);
        return ResponseEntity.ok(runService.weekly(sessionOwnership.requireOwnUserId(userId), n));
    }

    @GetMapping("/monthly")
    public ResponseEntity<List<RunPeriod>> monthly(@RequestParam(required = false) Long userId,
                                                   @RequestParam(required = false) Integer months) {
        int n = months == null ? 12 : Math.clamp(months, 1, MAX_MONTHS);
        return ResponseEntity.ok(runService.monthly(sessionOwnership.requireOwnUserId(userId), n));
    }

    @GetMapping("/{runId}")
    public ResponseEntity<RunDetail> get(@PathVariable Long runId,
                                         @RequestParam(required = false) Long userId) {
        return ResponseEntity.ok(runService.get(sessionOwnership.requireOwnUserId(userId), runId));
    }
}
