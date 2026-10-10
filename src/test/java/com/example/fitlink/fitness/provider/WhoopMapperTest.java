package com.example.fitlink.fitness.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WHOOP v2 JSON → FitLink's health records, on records shaped exactly as
 * WHOOP's API reference documents them (developer.whoop.com/api: field names
 * and nesting as published; the values are examples). Re-check against one
 * real response of each kind once access exists (WHOOP_ACTIVATION.md).
 */
class WhoopMapperTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @SuppressWarnings("unchecked")
    private static Map<String, Object> json(String s) throws Exception {
        return JSON.readValue(s, Map.class);
    }

    private static java.time.LocalDateTime local(String iso) {
        return OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }

    @Test
    @DisplayName("A scored cycle gives the day's strain and heart rate")
    void cycle() throws Exception {
        var c = WhoopMapper.cycle(json("""
                {"id": 93845, "user_id": 10129, "created_at": "2022-04-24T11:25:44.774Z",
                 "updated_at": "2022-04-24T14:25:44.774Z", "start": "2022-04-24T02:25:44.774Z",
                 "end": "2022-04-24T10:25:44.774Z", "timezone_offset": "-05:00", "score_state": "SCORED",
                 "score": {"strain": 5.2951527, "kilojoule": 8288.297, "average_heart_rate": 68, "max_heart_rate": 141}}
                """));
        assertThat(c.cycleId()).isEqualTo("93845");
        assertThat(c.start()).isEqualTo(local("2022-04-24T02:25:44.774Z"));
        assertThat(c.end()).isEqualTo(local("2022-04-24T10:25:44.774Z"));
        assertThat(c.strain()).isEqualTo(5.2951527);
        assertThat(c.averageHeartRate()).isEqualTo(68);
        assertThat(c.maxHeartRate()).isEqualTo(141);
        assertThat(c.kilojoules()).isEqualTo(8288.297);
    }

    @Test
    @DisplayName("Today's cycle has no end yet; an unscored one carries no numbers, not zeros")
    void openAndUnscoredCycle() throws Exception {
        var c = WhoopMapper.cycle(json("""
                {"id": 93846, "start": "2022-04-25T02:25:44.774Z", "end": null, "score_state": "PENDING_SCORE"}
                """));
        assertThat(c.end()).isNull();
        assertThat(c.strain()).isNull();
        assertThat(c.averageHeartRate()).isNull();
    }

    @Test
    @DisplayName("A recovery names its cycle and its sleep (v2: a UUID) and carries HRV and resting HR")
    void recovery() throws Exception {
        var r = WhoopMapper.recovery(json("""
                {"cycle_id": 93845, "sleep_id": "123e4567-e89b-12d3-a456-426614174000", "user_id": 10129,
                 "created_at": "2022-04-24T11:25:44.774Z", "updated_at": "2022-04-24T14:25:44.774Z",
                 "score_state": "SCORED",
                 "score": {"user_calibrating": false, "recovery_score": 44, "resting_heart_rate": 64,
                           "hrv_rmssd_milli": 31.813562, "spo2_percentage": 95.6875, "skin_temp_celsius": 33.7}}
                """));
        assertThat(r.cycleId()).isEqualTo("93845");
        assertThat(r.sleepId()).isEqualTo("123e4567-e89b-12d3-a456-426614174000");
        assertThat(r.recoveryScore()).isEqualTo(44);
        assertThat(r.restingHeartRate()).isEqualTo(64);
        assertThat(r.hrvRmssdMs()).isEqualTo(31.813562);
        assertThat(r.spo2Percent()).isEqualTo(95.6875);
        assertThat(r.skinTempCelsius()).isEqualTo(33.7);
    }

    @Test
    @DisplayName("A sleep's duration is light + slow-wave + REM, not time in bed")
    void sleep() throws Exception {
        var s = WhoopMapper.sleep(json("""
                {"id": "ecfc6a15-4661-442f-a9a4-f160dd7afae8", "cycle_id": 93845, "v1_id": 93845, "user_id": 10129,
                 "start": "2022-04-24T02:25:44.774Z", "end": "2022-04-24T10:25:44.774Z", "timezone_offset": "-05:00",
                 "nap": false, "score_state": "SCORED",
                 "score": {"stage_summary": {"total_in_bed_time_milli": 30272735, "total_awake_time_milli": 1403507,
                             "total_no_data_time_milli": 0, "total_light_sleep_time_milli": 14905851,
                             "total_slow_wave_sleep_time_milli": 6630370, "total_rem_sleep_time_milli": 5879573,
                             "sleep_cycle_count": 3, "disturbance_count": 12},
                           "sleep_needed": {"baseline_milli": 27395716, "need_from_sleep_debt_milli": 352230,
                             "need_from_recent_strain_milli": 208595, "need_from_recent_nap_milli": -12312},
                           "respiratory_rate": 16.11328125, "sleep_performance_percentage": 98,
                           "sleep_consistency_percentage": 90, "sleep_efficiency_percentage": 91.69533848}}
                """));
        assertThat(s.sleepId()).isEqualTo("ecfc6a15-4661-442f-a9a4-f160dd7afae8");
        assertThat(s.cycleId()).isEqualTo("93845");
        assertThat(s.nap()).isFalse();
        assertThat(s.sleepDurationMs()).isEqualTo(14905851L + 6630370L + 5879573L);
        assertThat(s.timeInBedMs()).isEqualTo(30272735L);
        assertThat(s.performancePercent()).isEqualTo(98.0);
        assertThat(s.efficiencyPercent()).isEqualTo(91.69533848);
        assertThat(s.respiratoryRate()).isEqualTo(16.11328125);
    }

    @Test
    @DisplayName("A workout keeps its sport, strain, heart rate and distance")
    void workout() throws Exception {
        var w = WhoopMapper.workout(json("""
                {"id": "ecfc6a15-4661-442f-a9a4-f160dd7afae8", "v1_id": 1043, "user_id": 9012,
                 "start": "2022-04-24T02:25:44.774Z", "end": "2022-04-24T10:25:44.774Z", "timezone_offset": "-05:00",
                 "sport_name": "running", "sport_id": 1, "score_state": "SCORED",
                 "score": {"strain": 8.2463, "average_heart_rate": 123, "max_heart_rate": 146,
                           "kilojoule": 1569.34033203125, "percent_recorded": 100, "distance_meter": 1772.77035916,
                           "altitude_gain_meter": 46.64384460449, "altitude_change_meter": -0.781372010707855,
                           "zone_durations": {"zone_zero_milli": 300000, "zone_one_milli": 600000,
                             "zone_two_milli": 900000, "zone_three_milli": 900000, "zone_four_milli": 600000,
                             "zone_five_milli": 300000}}}
                """));
        assertThat(w.workoutId()).isEqualTo("ecfc6a15-4661-442f-a9a4-f160dd7afae8");
        assertThat(w.sportName()).isEqualTo("running");
        assertThat(w.strain()).isEqualTo(8.2463);
        assertThat(w.averageHeartRate()).isEqualTo(123);
        assertThat(w.distanceMeters()).isEqualTo(1772.77035916);
    }

    @Test
    @DisplayName("Webhook signature: base64(HMAC-SHA256(secret, timestamp + raw body)); anything else is refused")
    void signature() {
        byte[] body = "{\"user_id\":10129,\"id\":\"x\",\"type\":\"sleep.updated\",\"trace_id\":\"t\"}"
                .getBytes(StandardCharsets.UTF_8);
        String sig = WhoopMapper.sign("secret", "1700000000000", body);
        assertThat(WhoopMapper.signatureMatches("secret", "1700000000000", body, sig)).isTrue();
        assertThat(WhoopMapper.signatureMatches("secret", "1700000000001", body, sig)).isFalse();
        assertThat(WhoopMapper.signatureMatches("other", "1700000000000", body, sig)).isFalse();
        byte[] tampered = body.clone();
        tampered[12] = '9';
        assertThat(WhoopMapper.signatureMatches("secret", "1700000000000", tampered, sig)).isFalse();
        // No secret configured verifies nothing — not even a signature of "".
        assertThat(WhoopMapper.signatureMatches("", "1700000000000", body, WhoopMapper.sign(" ", "1700000000000", body))).isFalse();
        assertThat(WhoopMapper.signatureMatches("secret", null, body, sig)).isFalse();
    }
}
