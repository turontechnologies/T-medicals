package com.turontechnologies.tmedicals.modules.roster.dto;

import jakarta.validation.constraints.Size;
import java.util.List;

/** Several shifts set or removed together (contract §12.2). */
public record ShiftsInput(@Size(max = 200, message = "Send at most 200 shifts at a time.") List<Line> shifts) {

    /** {@code remove: true} takes the shift away; otherwise {@code start} and {@code end} ("HH:mm") set it. */
    public record Line(String date, String staffId, String start, String end, Boolean remove) {}
}
