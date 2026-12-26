package com.turontechnologies.tmedicals.modules.roster.dto;

import com.turontechnologies.tmedicals.modules.roster.entity.ShiftTimes;
import com.turontechnologies.tmedicals.modules.roster.entity.ShiftTimes.Bands.Preset;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One week of the roster (contract §12.1). {@code shifts} and {@code coverage} are keyed by date,
 * then by staff ID or band. {@code copied} is only set by copy-week.
 */
public record RosterView(
        LocalDate week,
        List<LocalDate> days,
        List<Person> staff,
        Map<LocalDate, Map<String, ShiftTimes>> shifts,
        Map<LocalDate, Map<String, Integer>> coverage,
        List<Warning> warnings,
        List<Preset> presets,
        Integer copied) {

    public record Person(String id, String name, String title, Set<Department> departments, String photo) {}

    /** {@code rest}: under 8 hours between two shifts. {@code gap}: a band with nobody from a department. */
    public record Warning(String type, LocalDate date, String staffId, String text) {}

    public RosterView withCopied(int n) {
        return new RosterView(week, days, staff, shifts, coverage, warnings, presets, n);
    }
}
