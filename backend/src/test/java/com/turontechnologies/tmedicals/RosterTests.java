package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** The duty roster (contract §12) and a person's shifts (§11.7). */
class RosterTests extends HospitalApiTestBase {

    @org.springframework.beans.factory.annotation.Autowired
    private com.turontechnologies.tmedicals.common.time.HospitalCalendar calendar;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK);

    @Autowired JdbcTemplate jdbc;

    private LocalDate monday;
    private String nurse;
    private String nurseId;

    @BeforeEach
    void week() throws Exception {
        monday = calendar.today().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
        nurse = staffToken(Map.of(Module.CONSULTATION, 1, Module.ROSTER, 1), Set.of(Department.CONSULTATION));
        nurseId = lastStaffId;
    }

    @Test
    void settingShiftsShowsThemOnTheWeekAndTellsThePerson() throws Exception {
        JsonNode week = data(send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(
                        shift(0, nurseId, "07:00", "15:00"), shift(1, nurseId, "23:00", "07:00"))))
                .andExpect(status().isOk()));
        assertThat(week.get("week").asString()).isEqualTo(monday.toString());
        assertThat(week.get("days")).hasSize(7);
        JsonNode mon = week.get("shifts").get(monday.toString()).get(nurseId);
        assertThat(mon.get("band").asString()).isEqualTo("M");
        assertThat(mon.get("label").asString()).isEqualTo("7am – 3pm");
        assertThat(mon.get("hours").asDouble()).isEqualTo(8.0);
        assertThat(mon.get("overnight").asBoolean()).isFalse();
        JsonNode tue = week.get("shifts").get(monday.plusDays(1).toString()).get(nurseId);
        assertThat(tue.get("band").asString()).isEqualTo("N");
        assertThat(tue.get("overnight").asBoolean()).isTrue();
        assertThat(week.get("coverage").get(monday.toString()).get("M").asInt()).isEqualTo(1);
        assertThat(week.get("presets")).hasSize(3);
        assertThat(week.get("presets").get(0).get("start").asString()).isEqualTo("07:00");

        send(get(API + "/notifications?type=roster"), nurse, null)
                .andExpect(jsonPath("$.data.content[0].text").value("Your shifts changed on 2 days"))
                .andExpect(jsonPath("$.data.content[0].link.type").value("roster"));

        // Setting the same times again changes nothing and tells no one.
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(shift(0, nurseId, "07:00", "15:00"))))
                .andExpect(status().isOk());
        Map<String, Object> remove = new HashMap<>(Map.of("date", monday.plusDays(1).toString(), "staffId", nurseId,
                "remove", true));
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(remove)))
                .andExpect(jsonPath("$.data.shifts['" + monday.plusDays(1) + "']['" + nurseId + "']").doesNotExist());
        send(get(API + "/notifications?type=roster"), nurse, null)
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.content[0].text")
                        .value("Your shift changed: off on " + DAY.format(monday.plusDays(1))));

        // A department filter narrows the people, not the warnings.
        send(get(API + "/roster?week=" + monday.plusDays(3) + "&department=Pharmacy"), nurse, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.week").value(monday.toString()))
                .andExpect(jsonPath("$.data.staff[*].id", not(hasItem(nurseId))));
        send(get(API + "/roster?department=Kitchen"), nurse, null).andExpect(status().isBadRequest());
    }

    @Test
    void badShiftsAreRefusedAndNothingIsSaved() throws Exception {
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(shift(0, nurseId, "7", "15:00"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose a start and end time."));
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(shift(0, nurseId, "08:00", "08:00"))))
                .andExpect(jsonPath("$.message").value("The shift can’t start and end at the same time."));
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(shift(0, nurseId, "06:00", "23:00"))))
                .andExpect(jsonPath("$.message").value("A shift can be at most 16 hours."));
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of()))
                .andExpect(status().isBadRequest());
        send(put(API + "/roster/shifts"), nurse, Map.of("shifts", List.of(shift(0, nurseId, "07:00", "15:00"))))
                .andExpect(status().isForbidden());

        String suspended = staffToken(Map.of(Module.PHARMACY, 2), Set.of(Department.PHARMACY));
        assertThat(suspended).isNotBlank();
        String suspendedId = lastStaffId;
        jdbc.update("update staff set status = 'Suspended' where id = ?", suspendedId);
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(
                        shift(0, nurseId, "07:00", "15:00"), shift(0, suspendedId, "07:00", "15:00"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(nameOf(suspendedId) + " is suspended and can’t be rostered."));
        send(get(API + "/roster?week=" + monday), admin, null)
                .andExpect(jsonPath("$.data.shifts['" + monday + "']['" + nurseId + "']").doesNotExist())
                .andExpect(jsonPath("$.data.staff[*].id", not(hasItem(suspendedId))));
    }

    @Test
    void warningsFlagShortRestAndUncoveredShifts() throws Exception {
        String pharmacist = staffToken(Map.of(Module.PHARMACY, 2), Set.of(Department.PHARMACY));
        String pharmacistId = lastStaffId;
        assertThat(pharmacist).isNotBlank();
        JsonNode week = data(send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(
                        shift(0, nurseId, "15:00", "23:00"), shift(1, nurseId, "07:00", "15:00"),
                        shift(2, nurseId, "23:00", "07:00"), shift(3, nurseId, "07:00", "15:00"),
                        shift(0, pharmacistId, "07:00", "15:00"))))
                .andExpect(status().isOk()));
        List<String> texts = week.get("warnings").valueStream().map(w -> w.get("text").asString()).toList();
        assertThat(texts).contains(
                nameOf(nurseId)
                        + " gets no rest between " + DAY.format(monday.plusDays(2)) + " (11pm – 7am) and "
                        + DAY.format(monday.plusDays(3)) + " (7am – 3pm)",
                "No consultation staff on a morning shift, " + DAY.format(monday),
                "No pharmacy staff on an afternoon shift, " + DAY.format(monday));
        // 15:00–23:00 then 07:00 the next day is exactly 8 hours: no warning.
        assertThat(texts).noneMatch(t -> t.contains(DAY.format(monday) + " (3pm – 11pm)"));
        assertThat(texts).noneMatch(t -> t.equals("No pharmacy staff on a morning shift, " + DAY.format(monday)));
        // Sundays have no gap warnings.
        assertThat(texts).noneMatch(t -> t.endsWith(DAY.format(monday.plusDays(6))) && t.startsWith("No "));
        JsonNode rest = week.get("warnings").valueStream().filter(w -> w.get("type").asString().equals("rest"))
                .findFirst().orElseThrow();
        assertThat(rest.get("staffId").asString()).isEqualTo(nurseId);
        assertThat(rest.get("date").asString()).isEqualTo(monday.plusDays(3).toString());
    }

    @Test
    void copyingAWeekFillsEmptyCellsOrReplacesTheWeek() throws Exception {
        LocalDate next = monday.plusWeeks(1);
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(
                shift(0, nurseId, "07:00", "15:00"), shift(1, nurseId, "07:00", "15:00"),
                shift(7, nurseId, "15:00", "23:00"), shift(9, nurseId, "23:00", "07:00")))).andExpect(status().isOk());

        send(post(API + "/roster/copy-week"), admin, Map.of("fromWeek", monday.toString(), "toWeek", next.toString(),
                        "overwrite", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.copied").value(1))
                .andExpect(jsonPath("$.data.shifts['" + next + "']['" + nurseId + "'].start").value("15:00"))
                .andExpect(jsonPath("$.data.shifts['" + next.plusDays(1) + "']['" + nurseId + "'].start").value("07:00"))
                .andExpect(jsonPath("$.data.shifts['" + next.plusDays(2) + "']['" + nurseId + "'].start").value("23:00"));

        send(post(API + "/roster/copy-week"), admin, Map.of("fromWeek", monday.toString(), "toWeek", next.toString(),
                        "overwrite", true))
                .andExpect(jsonPath("$.data.copied").value(2))
                .andExpect(jsonPath("$.data.shifts['" + next + "']['" + nurseId + "'].start").value("07:00"))
                .andExpect(jsonPath("$.data.shifts['" + next.plusDays(2) + "']['" + nurseId + "']").doesNotExist());

        send(post(API + "/roster/copy-week"), admin, Map.of("fromWeek", monday.toString(), "toWeek", monday.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aPersonsShiftsListEveryDayWithHoursAndUpcomingCounts() throws Exception {
        LocalDate today = calendar.today();
        LocalDate thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Map<String, Object> a = new HashMap<>(Map.of("date", today.toString(), "staffId", nurseId,
                "start", "08:00", "end", "20:00"));
        Map<String, Object> b = new HashMap<>(Map.of("date", today.plusDays(20).toString(), "staffId", nurseId,
                "start", "08:00", "end", "16:00"));
        send(put(API + "/roster/shifts"), admin, Map.of("shifts", List.of(a, b))).andExpect(status().isOk());

        JsonNode shifts = data(send(get(API + "/staff/" + nurseId + "/shifts"), admin, null).andExpect(status().isOk()));
        assertThat(shifts.get("hoursThisWeek").asDouble()).isEqualTo(12.0);
        assertThat(shifts.get("upcoming14Days").asInt()).isEqualTo(1);
        assertThat(shifts.get("days")).hasSize(21);
        assertThat(shifts.get("days").get(7).get("date").asString()).isEqualTo(today.toString());
        assertThat(shifts.get("days").get(7).get("shift").get("label").asString()).isEqualTo("8am – 8pm");
        assertThat(shifts.get("days").get(0).get("shift").isNull()).isTrue();
        assertThat(thisMonday).isBeforeOrEqualTo(today);

        send(get(API + "/staff/" + nurseId + "/shifts"), nurse, null).andExpect(status().isForbidden());
        send(get(API + "/staff/NOPE-ST1/shifts"), admin, null).andExpect(status().isNotFound());
    }

    /* ---------- Helpers ---------- */

    private Map<String, Object> shift(int day, String staffId, String start, String end) {
        return Map.of("date", monday.plusDays(day).toString(), "staffId", staffId, "start", start, "end", end);
    }

    private String nameOf(String staffId) {
        return jdbc.queryForObject("select name from staff where id = ?", String.class, staffId);
    }
}
