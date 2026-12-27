package com.turontechnologies.tmedicals.common.time;

import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The buckets of a money-over-time chart, as {@code timeSeries} in charts.tsx makes them: the last 30 days, the last
 * 12 weeks (Monday to Sunday) or the last 12 months, oldest first.
 */
public final class ChartBuckets {

    /** {@code from} and {@code to} are both included. */
    public record Bucket(String label, String tip, LocalDate from, LocalDate to) {}

    private ChartBuckets() {}

    /** @param granularity daily, weekly or monthly */
    public static List<Bucket> of(String granularity, LocalDate today) {
        List<Bucket> out = new ArrayList<>();
        switch (granularity) {
            case "daily" -> {
                for (int i = 29; i >= 0; i--) {
                    LocalDate d = today.minusDays(i);
                    out.add(new Bucket(dayMonth(d), full(d), d, d));
                }
            }
            case "weekly" -> {
                LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                for (int i = 11; i >= 0; i--) {
                    LocalDate a = monday.minusWeeks(i);
                    out.add(new Bucket(dayMonth(a), "Week of " + full(a), a, a.plusDays(6)));
                }
            }
            case "monthly" -> {
                LocalDate first = today.withDayOfMonth(1);
                for (int i = 11; i >= 0; i--) {
                    LocalDate a = first.minusMonths(i);
                    out.add(new Bucket(month(a), month(a) + " " + a.getYear(), a,
                            a.with(TemporalAdjusters.lastDayOfMonth())));
                }
            }
            default -> throw new BadRequestException("Choose daily, weekly or monthly.");
        }
        return out;
    }

    /** Always three letters ("Sep"). */
    private static String month(LocalDate d) {
        return d.getMonth().getDisplayName(TextStyle.SHORT, Locale.UK).substring(0, 3);
    }

    /** "21 Dec" */
    private static String dayMonth(LocalDate d) {
        return d.getDayOfMonth() + " " + month(d);
    }

    /** "21 Dec 2026" */
    private static String full(LocalDate d) {
        return dayMonth(d) + " " + d.getYear();
    }
}
