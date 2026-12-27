package com.turontechnologies.tmedicals.modules.roster.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.roster.entity.ShiftTimes;
import java.time.LocalDate;
import java.util.List;

/** One person's shifts (contract §11.7). {@code shift} is null on days off. */
public record StaffShifts(double hoursThisWeek, int upcoming14Days, List<Day> days) {

    public record Day(LocalDate date, @JsonInclude(JsonInclude.Include.ALWAYS) ShiftTimes shift) {}
}
