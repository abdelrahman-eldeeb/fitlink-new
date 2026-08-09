package com.example.fitlink.reporting.service;

import com.example.fitlink.reporting.dto.ReportingDtos.TrendPoint;
import com.example.fitlink.reporting.model.ReportPeriod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/** Buckets a list of dated amounts into the labeled points the frontend's
 *  existing LineChart component expects, at a granularity appropriate to the
 *  selected reporting period. */
final class TrendBucketUtil {
    private TrendBucketUtil() {}

    record Entry(LocalDateTime timestamp, BigDecimal amount) {}

    static List<TrendPoint> bucket(ReportPeriod period, List<Entry> entries) {
        LinkedHashMap<String, BigDecimal> buckets = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();

        switch (period) {
            case DAY -> {
                // Three-hour blocks across the day: hourly would be 24 mostly
                // empty columns on a phone-width chart.
                DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
                for (int h = 0; h < 24; h += 3) {
                    buckets.put(LocalDate.now().atStartOfDay().plusHours(h).format(fmt), BigDecimal.ZERO);
                }
                for (Entry e : entries) {
                    int block = (e.timestamp().getHour() / 3) * 3;
                    String key = LocalDate.now().atStartOfDay().plusHours(block).format(fmt);
                    if (buckets.containsKey(key)) buckets.merge(key, e.amount(), BigDecimal::add);
                }
            }
            case WEEK -> {
                DateTimeFormatter fmt = DateTimeFormatter.ofPattern("EEE d");
                for (int i = 6; i >= 0; i--) buckets.put(today.minusDays(i).format(fmt), BigDecimal.ZERO);
                for (Entry e : entries) {
                    String key = e.timestamp().toLocalDate().format(fmt);
                    if (buckets.containsKey(key)) buckets.merge(key, e.amount(), BigDecimal::add);
                }
            }
            case MONTH -> {
                for (int i = 1; i <= 4; i++) buckets.put("Week " + i, BigDecimal.ZERO);
                LocalDate start = today.minusDays(27);
                for (Entry e : entries) {
                    long daysSinceStart = ChronoUnit.DAYS.between(start, e.timestamp().toLocalDate());
                    int weekIndex = Math.max(1, Math.min(4, (int) Math.floor(daysSinceStart / 7.0) + 1));
                    buckets.merge("Week " + weekIndex, e.amount(), BigDecimal::add);
                }
            }
            case YEAR, ALL -> {
                for (int i = 11; i >= 0; i--) {
                    LocalDate d = today.minusMonths(i);
                    buckets.put(d.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getYear(), BigDecimal.ZERO);
                }
                for (Entry e : entries) {
                    LocalDate d = e.timestamp().toLocalDate();
                    String key = d.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getYear();
                    if (buckets.containsKey(key)) buckets.merge(key, e.amount(), BigDecimal::add);
                }
            }
        }

        List<TrendPoint> points = new ArrayList<>();
        buckets.forEach((k, v) -> points.add(new TrendPoint(k, v)));
        return points;
    }
}
