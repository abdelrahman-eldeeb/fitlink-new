package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.fitness.provider.RunActivityTypes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** Pace, run filtering and ranges — the arithmetic My Runs shows. */
class RunCalculationsTest {

    @Test
    @DisplayName("pace is seconds per km over moving time: 5.24 km in 28:41 is 5:28 /km")
    void pace() {
        Double pace = RunMath.paceSecondsPerKm(5240.0, 1721);
        assertThat(pace).isCloseTo(328.4, within(0.1));
        assertThat((int) (pace / 60)).isEqualTo(5);
        assertThat(Math.round(pace % 60)).isEqualTo(28);
    }

    @Test
    @DisplayName("no distance or no time is no pace — never zero, never infinite")
    void paceNeedsBoth() {
        assertThat(RunMath.paceSecondsPerKm(null, 1721)).isNull();
        assertThat(RunMath.paceSecondsPerKm(5240.0, null)).isNull();
        assertThat(RunMath.paceSecondsPerKm(0.0, 1721)).isNull();
        assertThat(RunMath.paceSecondsPerKm(5240.0, 0)).isNull();
        assertThat(RunMath.speedMps(5240.0, 1721)).isCloseTo(3.045, within(0.001));
        assertThat(RunMath.speedMps(5240.0, 0)).isNull();
    }

    @Test
    @DisplayName("only Run, TrailRun and VirtualRun count as runs")
    void runTypes() {
        assertThat(RunActivityTypes.isRun("Run")).isTrue();
        assertThat(RunActivityTypes.isRun("TrailRun")).isTrue();
        assertThat(RunActivityTypes.isRun("VirtualRun")).isTrue();
        assertThat(RunActivityTypes.isRun("Ride")).isFalse();
        assertThat(RunActivityTypes.isRun("Walk")).isFalse();
        assertThat(RunActivityTypes.isRun("run")).as("Strava's exact names").isFalse();
        assertThat(RunActivityTypes.isRun(null)).isFalse();
    }

    @Test
    @DisplayName("ranges: week from Monday, month from the 1st, 30 days inclusive of today, all unbounded")
    void ranges() {
        LocalDate thursday = LocalDate.of(2026, 10, 8);
        assertThat(RunRange.WEEK.from(thursday)).isEqualTo(LocalDate.of(2026, 10, 5).atStartOfDay());
        assertThat(RunRange.WEEK.from(LocalDate.of(2026, 10, 5))).isEqualTo(LocalDate.of(2026, 10, 5).atStartOfDay());
        assertThat(RunRange.MONTH.from(thursday)).isEqualTo(LocalDate.of(2026, 10, 1).atStartOfDay());
        assertThat(RunRange.LAST_30_DAYS.from(thursday)).isEqualTo(LocalDate.of(2026, 9, 9).atStartOfDay());
        assertThat(RunRange.ALL.from(thursday)).isNull();
        assertThat(RunRange.parse("30d")).isEqualTo(RunRange.LAST_30_DAYS);
        assertThat(RunRange.parse(null)).isEqualTo(RunRange.ALL);
        assertThatThrownBy(() -> RunRange.parse("year")).isInstanceOf(BadRequestException.class);
    }
}
