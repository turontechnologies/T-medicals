package com.turontechnologies.tmedicals.modules.billing.controller;

import com.turontechnologies.tmedicals.common.csv.Csv;
import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Shared rules for the CSV exports. */
final class Exports {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Africa/Lagos"));

    private Exports() {}

    /** One row more than allowed, so a too-large export is noticed rather than cut short. */
    static Pageable firstRows(Sort sort) {
        return PageRequest.of(0, Csv.MAX_ROWS + 1, sort);
    }

    static void checkSize(int rows) {
        if (rows > Csv.MAX_ROWS) {
            throw new BadRequestException("Narrow the dates: an export can hold up to 10,000 rows.");
        }
    }

    static String filename(String what, LocalDate from, LocalDate to) {
        if (from == null && to == null) return what + ".csv";
        return "%s-%s-to-%s.csv".formatted(what, from == null ? "start" : from, to == null ? "today" : to);
    }

    static String date(Instant at) {
        return at == null ? "" : DATE_TIME.format(at);
    }
}
