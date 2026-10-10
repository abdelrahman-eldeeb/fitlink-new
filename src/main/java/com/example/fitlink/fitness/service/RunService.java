package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.fitness.dto.FitnessDtos.RunDetail;
import com.example.fitlink.fitness.dto.FitnessDtos.RunPage;
import com.example.fitlink.fitness.dto.FitnessDtos.RunPeriod;
import com.example.fitlink.fitness.dto.FitnessDtos.RunStats;
import com.example.fitlink.fitness.dto.FitnessDtos.RunSummary;
import com.example.fitlink.fitness.model.Run;
import com.example.fitlink.fitness.repository.RunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * My Runs, read. Everything comes from the {@code runs} table — no provider
 * is called to render a list, a run or a total — and every read is scoped to
 * the user id the controller took from the session.
 */
@Service
@RequiredArgsConstructor
public class RunService {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 50;

    private final RunRepository runRepository;

    @Transactional(readOnly = true)
    public RunPage list(Long userId, RunRange range, Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        Page<Run> result = runRepository.pageVisible(userId, fromOrBeginning(range), PageRequest.of(p, s));
        return new RunPage(result.getContent().stream().map(RunService::summary).toList(),
                result.getNumber(), result.getSize(), result.hasNext(), result.getTotalElements());
    }

    /** 404 for a run that is not the caller's, exactly as for one that does
     *  not exist — "not yours" would confirm the id is real. */
    @Transactional(readOnly = true)
    public RunDetail get(Long userId, Long runId) {
        Run r = runRepository.findVisible(runId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Run not found"));
        return new RunDetail(r.getId(), r.getSource().name(), r.getName(), r.getSportType(), r.getStartTime(),
                r.getDistanceMeters(), r.getMovingTimeSeconds(), r.getElapsedTimeSeconds(),
                RunMath.paceSecondsPerKm(r.getDistanceMeters(), r.getMovingTimeSeconds()),
                r.getAverageSpeedMps() != null ? r.getAverageSpeedMps()
                        : RunMath.speedMps(r.getDistanceMeters(), r.getMovingTimeSeconds()),
                r.getMaxSpeedMps(), r.getTotalElevationGainMeters(), r.getAverageHeartrate(),
                r.getMaxHeartrate(), r.getCalories(), r.getStartLatitude(), r.getStartLongitude(),
                r.getEndLatitude(), r.getEndLongitude(), r.getRoutePolyline(), r.getDescription(),
                r.getCreatedAt(), r.getUpdatedAt());
    }

    @Transactional(readOnly = true)
    public RunStats stats(Long userId, RunRange range) {
        LocalDateTime from = range.from(LocalDate.now());
        RunRepository.Totals t = runRepository.totals(userId, from == null ? RunRange.BEGINNING : from);
        return new RunStats(range.key(), from, t.getRuns(), t.getDistance(), t.getMoving(),
                RunMath.paceSecondsPerKm(t.getPacedDistance(), t.getPacedMoving()),
                RunMath.speedMps(t.getPacedDistance(), t.getPacedMoving()),
                t.getLongest(), t.getElevation());
    }

    /** The last {@code weeks} weeks, Monday-start, oldest first, gaps as zero. */
    @Transactional(readOnly = true)
    public List<RunPeriod> weekly(Long userId, int weeks) {
        LocalDate first = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .minusWeeks(weeks - 1L);
        return periods(userId, "week", first, weeks, d -> d.plusWeeks(1));
    }

    /** The last {@code months} calendar months, oldest first, gaps as zero. */
    @Transactional(readOnly = true)
    public List<RunPeriod> monthly(Long userId, int months) {
        LocalDate first = LocalDate.now().withDayOfMonth(1).minusMonths(months - 1L);
        return periods(userId, "month", first, months, d -> d.plusMonths(1));
    }

    private List<RunPeriod> periods(Long userId, String unit, LocalDate first, int count,
                                    java.util.function.UnaryOperator<LocalDate> next) {
        Map<LocalDate, RunRepository.Bucket> found = new HashMap<>();
        for (RunRepository.Bucket b : runRepository.buckets(userId, unit, first.atStartOfDay())) {
            found.put(LocalDateTime.ofInstant(b.getBucket().toInstant(), ZoneId.systemDefault()).toLocalDate(), b);
        }
        List<RunPeriod> out = new ArrayList<>(count);
        LocalDate d = first;
        for (int i = 0; i < count; i++, d = next.apply(d)) {
            RunRepository.Bucket b = found.get(d);
            out.add(b == null ? new RunPeriod(d, 0, 0, 0)
                    : new RunPeriod(d, b.getRuns(), b.getDistance(), b.getMoving()));
        }
        return out;
    }

    private static LocalDateTime fromOrBeginning(RunRange range) {
        LocalDateTime from = range.from(LocalDate.now());
        return from == null ? RunRange.BEGINNING : from;
    }

    static RunSummary summary(Run r) {
        return new RunSummary(r.getId(), r.getSource().name(), r.getName(), r.getSportType(), r.getStartTime(),
                r.getDistanceMeters(), r.getMovingTimeSeconds(),
                RunMath.paceSecondsPerKm(r.getDistanceMeters(), r.getMovingTimeSeconds()));
    }
}
