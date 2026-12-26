package com.turontechnologies.tmedicals.modules.roster.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.regex.Pattern;

/**
 * {@code shiftInfo} in core.ts: a shift's length, its band (from the start time) and its label.
 * Morning starts 05:00–11:59, Afternoon 12:00–18:59, Night otherwise.
 */
public record ShiftTimes(
        String start, String end, String band, String bandLabel, String label, double hours, boolean overnight,
        @JsonIgnore int startMinutes, @JsonIgnore int minutes) {

    private static final Pattern HH_MM = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");

    public static boolean valid(String t) {
        return t != null && HH_MM.matcher(t).matches();
    }

    public static ShiftTimes of(String start, String end) {
        int s = minutes(start);
        int e = minutes(end);
        int mins = e > s ? e - s : 1440 - s + e;
        int h = s / 60;
        String band = h >= 5 && h < 12 ? "M" : h >= 12 && h < 19 ? "A" : "N";
        return new ShiftTimes(start, end, band, Bands.label(band), time(start) + " – " + time(end), mins / 60.0,
                e <= s, s, mins);
    }

    /** {@code fmtTime} in core.ts: "7am", "3:30pm". */
    static String time(String t) {
        int mm = minutes(t);
        int h = mm / 60;
        int m = mm % 60;
        String ap = h < 12 ? "am" : "pm";
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return h12 + (m == 0 ? "" : ":" + String.format("%02d", m)) + ap;
    }

    private static int minutes(String t) {
        return Integer.parseInt(t.substring(0, 2)) * 60 + Integer.parseInt(t.substring(3, 5));
    }

    /** The presets in the shift dialog ({@code SHIFTS} in core.ts). */
    public static final class Bands {
        private Bands() {}

        public record Preset(String key, String label, String time, String start, String end) {}

        public static final java.util.List<Preset> PRESETS = java.util.List.of(
                new Preset("M", "Morning", "7am – 3pm", "07:00", "15:00"),
                new Preset("A", "Afternoon", "3pm – 11pm", "15:00", "23:00"),
                new Preset("N", "Night", "11pm – 7am", "23:00", "07:00"));

        public static String label(String band) {
            return switch (band) {
                case "M" -> "Morning";
                case "A" -> "Afternoon";
                default -> "Night";
            };
        }
    }
}
