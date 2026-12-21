package com.turontechnologies.tmedicals.common.time;

import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.config.AppProperties;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import org.springframework.stereotype.Component;

/** Calendar dates in the hospitals' timezone. "Today" and date filters always go through here. */
@Component
public class HospitalCalendar {

    private final Clock clock;
    private final ZoneId zone;

    public HospitalCalendar(Clock clock, AppProperties props) {
        this.clock = clock;
        this.zone = props.timezone();
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }

    public ZoneId zone() {
        return zone;
    }

    public Instant now() {
        return clock.instant();
    }

    public Instant startOf(LocalDate day) {
        return day.atStartOfDay(zone).toInstant();
    }

    public int age(LocalDate dob) {
        return dob == null ? 0 : Math.max(0, Period.between(dob, today()).getYears());
    }

    /** A half-open range of instants for a [from, to] pair of calendar days. */
    public record Range(Instant from, Instant to) {}

    /** Either bound may be null for an open range. */
    public Range range(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new BadRequestException("The end date is before the start date.");
        }
        return new Range(from == null ? null : startOf(from), to == null ? null : startOf(to.plusDays(1)));
    }

    /** Today, this week (from Monday), this month or this year, up to today. */
    public LocalDate[] period(String period, LocalDate from, LocalDate to) {
        LocalDate today = today();
        return switch (period == null ? "month" : period) {
            case "today" -> new LocalDate[] {today, today};
            case "week" -> new LocalDate[] {today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), today};
            case "month" -> new LocalDate[] {today.withDayOfMonth(1), today};
            case "year" -> new LocalDate[] {today.withDayOfYear(1), today};
            case "custom" -> {
                if (from == null || to == null) throw new BadRequestException("Choose a start and end date.");
                yield new LocalDate[] {from, to};
            }
            default -> throw new BadRequestException("Choose today, week, month, year or custom.");
        };
    }
}
