package com.example.fitlink.fitness.provider;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Map;

/**
 * WHOOP's v2 JSON → {@link ProviderHealth}, and WHOOP's webhook signature.
 * Pure functions, so they are tested against WHOOP's documented sample
 * responses without a network (WhoopMapperTest).
 *
 * <p>Field names are WHOOP's own, from developer.whoop.com/api (checked
 * 2026-09-26 and again 2026-10-08). A score is read only when
 * {@code score_state} is {@code SCORED}; WHOOP also reports days still being
 * scored or unscorable, and those carry no numbers here rather than zeros.
 *
 * <p>Once real access exists, compare one real response of each kind with
 * these mappings before trusting the screen (WHOOP_ACTIVATION.md, step 6).
 */
public final class WhoopMapper {
    private WhoopMapper() {}

    static final String SCORED = "SCORED";

    /** GET /v2/cycle record. */
    public static ProviderHealth.Cycle cycle(Map<String, Object> c) {
        Map<?, ?> s = score(c);
        return new ProviderHealth.Cycle(
                str(c.get("id")), time(c.get("start")), time(c.get("end")),
                s == null ? null : dbl(s.get("strain")),
                s == null ? null : integer(s.get("average_heart_rate")),
                s == null ? null : integer(s.get("max_heart_rate")),
                s == null ? null : dbl(s.get("kilojoule")));
    }

    /** GET /v2/recovery record. Keyed by its cycle; names its sleep. */
    public static ProviderHealth.Recovery recovery(Map<String, Object> r) {
        Map<?, ?> s = score(r);
        Integer score = s == null ? null : integer(s.get("recovery_score"));
        return new ProviderHealth.Recovery(
                str(r.get("cycle_id")), str(r.get("sleep_id")),
                score == null ? null : Math.max(0, Math.min(100, score)),
                s == null ? null : dbl(s.get("hrv_rmssd_milli")),
                s == null ? null : integer(s.get("resting_heart_rate")),
                s == null ? null : dbl(s.get("spo2_percentage")),
                s == null ? null : dbl(s.get("skin_temp_celsius")));
    }

    /** GET /v2/activity/sleep record. */
    public static ProviderHealth.Sleep sleep(Map<String, Object> sl) {
        Map<?, ?> s = score(sl);
        Long inBed = null, asleep = null;
        if (s != null && s.get("stage_summary") instanceof Map<?, ?> stages) {
            inBed = lng(stages.get("total_in_bed_time_milli"));
            Long light = lng(stages.get("total_light_sleep_time_milli"));
            Long deep = lng(stages.get("total_slow_wave_sleep_time_milli"));
            Long rem = lng(stages.get("total_rem_sleep_time_milli"));
            if (light != null || deep != null || rem != null) {
                asleep = (light == null ? 0 : light) + (deep == null ? 0 : deep) + (rem == null ? 0 : rem);
            }
        }
        return new ProviderHealth.Sleep(
                str(sl.get("id")), str(sl.get("cycle_id")), time(sl.get("start")), time(sl.get("end")),
                Boolean.TRUE.equals(sl.get("nap")), asleep, inBed,
                s == null ? null : dbl(s.get("sleep_performance_percentage")),
                s == null ? null : dbl(s.get("sleep_efficiency_percentage")),
                s == null ? null : dbl(s.get("respiratory_rate")));
    }

    /** GET /v2/activity/workout record. */
    public static ProviderHealth.Workout workout(Map<String, Object> w) {
        Map<?, ?> s = score(w);
        return new ProviderHealth.Workout(
                str(w.get("id")), str(w.get("sport_name")), time(w.get("start")), time(w.get("end")),
                s == null ? null : dbl(s.get("strain")),
                s == null ? null : integer(s.get("average_heart_rate")),
                s == null ? null : integer(s.get("max_heart_rate")),
                s == null ? null : dbl(s.get("kilojoule")),
                s == null ? null : dbl(s.get("distance_meter")));
    }

    /**
     * WHOOP signs each webhook delivery: base64(HMAC-SHA256(client secret,
     * X-WHOOP-Signature-Timestamp + raw body)), sent as X-WHOOP-Signature.
     * Compared in constant time. A blank secret verifies nothing.
     */
    public static boolean signatureMatches(String secret, String timestamp, byte[] rawBody, String signature) {
        if (secret == null || secret.isBlank() || timestamp == null || rawBody == null || signature == null) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));
            byte[] expected = Base64.getEncoder().encode(mac.doFinal(rawBody));
            return MessageDigest.isEqual(expected, signature.trim().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    /** The signature itself, for the mock and tests. */
    public static String sign(String secret, String timestamp, byte[] rawBody) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(mac.doFinal(rawBody));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private static Map<?, ?> score(Map<String, Object> record) {
        return SCORED.equals(record.get("score_state")) && record.get("score") instanceof Map<?, ?> s ? s : null;
    }

    /** ISO-8601 UTC ("2022-04-24T11:25:44.774Z") → the deployment's local time. */
    static LocalDateTime time(Object v) {
        if (!(v instanceof String s) || s.isBlank()) return null;
        try {
            return OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private static Integer integer(Object v) {
        return v instanceof Number n ? Integer.valueOf((int) Math.round(n.doubleValue())) : null;
    }

    private static Long lng(Object v) {
        return v instanceof Number n ? n.longValue() : null;
    }

    private static Double dbl(Object v) {
        return v instanceof Number n ? n.doubleValue() : null;
    }
}
