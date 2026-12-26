package com.turontechnologies.tmedicals.modules.roster.service;

import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.modules.notifications.entity.NotificationType;
import com.turontechnologies.tmedicals.modules.notifications.service.NotificationLink;
import com.turontechnologies.tmedicals.modules.notifications.service.Notifier;
import com.turontechnologies.tmedicals.modules.roster.dto.CopyWeekInput;
import com.turontechnologies.tmedicals.modules.roster.dto.RosterView;
import com.turontechnologies.tmedicals.modules.roster.dto.RosterView.Person;
import com.turontechnologies.tmedicals.modules.roster.dto.RosterView.Warning;
import com.turontechnologies.tmedicals.modules.roster.dto.ShiftsInput;
import com.turontechnologies.tmedicals.modules.roster.dto.StaffShifts;
import com.turontechnologies.tmedicals.modules.roster.entity.Shift;
import com.turontechnologies.tmedicals.modules.roster.entity.ShiftTimes;
import com.turontechnologies.tmedicals.modules.roster.repository.ShiftRepository;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory.Member;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The duty roster (contract §12) and one person's shifts (§11.7). Rules follow {@code core.ts}. */
@Service
@RequiredArgsConstructor
@Transactional
public class RosterService {

    static final String ENTITY = "Roster";
    private static final int MAX_MINUTES = 16 * 60;
    private static final int MIN_REST = 8 * 60;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK);
    /** Departments that need someone on every morning and afternoon shift, Monday to Saturday. */
    private static final List<Department> COVERED = List.of(Department.CONSULTATION, Department.PHARMACY);

    private final ShiftRepository shifts;
    private final StaffDirectory staff;
    private final CurrentUser currentUser;
    private final IdGenerator ids;
    private final AuditService audit;
    private final Notifier notifier;
    private final HospitalCalendar calendar;

    /* ---------- §12.1 ---------- */

    @Transactional(readOnly = true)
    public RosterView week(String week, String department) {
        currentUser.require(Module.ROSTER, 1, "view the roster");
        Department dept = department == null || department.isBlank() ? null : department(department);
        return view(currentUser.hospitalId(), monday(week, "week"), dept);
    }

    /* ---------- §12.2 ---------- */

    public RosterView set(ShiftsInput input) {
        currentUser.require(Module.ROSTER, 2, "edit shifts");
        String hospitalId = currentUser.hospitalId();
        List<ShiftsInput.Line> lines = input == null || input.shifts() == null ? List.of() : input.shifts();
        if (lines.isEmpty()) throw new BadRequestException("Add at least one shift.");
        if (lines.size() > 200) throw new BadRequestException("Send at most 200 shifts at a time.");

        // Check every line before changing anything: the set is applied together or not at all.
        record Cell(LocalDate day, String staffId, ShiftTimes times) {}
        List<Cell> cells = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ShiftsInput.Line l : lines) {
            if (l == null) throw new BadRequestException("Choose a date and a staff member for each shift.");
            LocalDate day = date(l.date());
            if (l.staffId() == null || l.staffId().isBlank())
                throw new BadRequestException("Choose a date and a staff member for each shift.");
            if (!seen.add(day + "|" + l.staffId()))
                throw new BadRequestException("Each person can have only one shift a day.");
            cells.add(new Cell(day, l.staffId(), Boolean.TRUE.equals(l.remove()) ? null : times(l.start(), l.end())));
        }
        Map<String, Member> people = staff.members(hospitalId, seen.stream().map(k -> k.substring(11)).toList());
        for (Cell c : cells) {
            Member m = people.get(c.staffId());
            if (m == null) throw new ResourceNotFoundException("Staff member", c.staffId());
            if (c.times() != null && !m.active())
                throw new ConflictException(m.name() + " is suspended and can’t be rostered.");
        }

        Map<String, Shift> existing = byCell(shifts.cells(hospitalId, people.keySet(),
                cells.stream().map(Cell::day).collect(Collectors.toSet())));
        Changes changes = new Changes(hospitalId, people);
        for (Cell c : cells) changes.apply(existing.get(key(c.day(), c.staffId())), c.day(), c.staffId(), c.times());
        changes.finish();
        return view(hospitalId, cells.getFirst().day().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), null);
    }

    /* ---------- §12.3 ---------- */

    public RosterView copyWeek(CopyWeekInput input) {
        currentUser.require(Module.ROSTER, 2, "edit shifts");
        String hospitalId = currentUser.hospitalId();
        if (input == null || input.fromWeek() == null || input.toWeek() == null)
            throw new BadRequestException("Choose the week to copy from and the week to copy to.");
        LocalDate from = monday(input.fromWeek(), "fromWeek");
        LocalDate to = monday(input.toWeek(), "toWeek");
        if (from.equals(to)) throw new BadRequestException("Choose a different week to copy to.");
        boolean overwrite = Boolean.TRUE.equals(input.overwrite());

        List<Member> active = staff.activeMembers(hospitalId);
        Map<String, Member> people = active.stream().collect(Collectors.toMap(Member::id, m -> m));
        Map<String, Shift> source = byCell(shifts.between(hospitalId, from, from.plusDays(6)));
        Map<String, Shift> target = byCell(shifts.lockBetween(hospitalId, to, to.plusDays(6)));
        Changes changes = new Changes(hospitalId, people);
        int copied = 0;
        for (int i = 0; i < 7; i++) {
            for (Member m : active) {
                Shift src = source.get(key(from.plusDays(i), m.id()));
                Shift dst = target.get(key(to.plusDays(i), m.id()));
                if (src == null && (!overwrite || dst == null)) continue;
                if (src != null && dst != null && !overwrite) continue;
                ShiftTimes times = src == null ? null : src.times();
                changes.apply(dst, to.plusDays(i), m.id(), times);
                if (times != null) copied++;
            }
        }
        changes.finish();
        audit.record(hospitalId, "Roster week copied", ENTITY, to.toString(),
                List.of(new FieldChange("Week", from.toString(), to.toString()),
                        new FieldChange("Shifts copied", null, copied)));
        return view(hospitalId, to, null).withCopied(copied);
    }

    /* ---------- §11.7 ---------- */

    @Transactional(readOnly = true)
    public StaffShifts forStaff(String staffId, String fromText, String toText) {
        currentUser.require(Module.STAFF, 1, "view staff");
        String hospitalId = currentUser.hospitalId();
        if (!staff.members(hospitalId, List.of(staffId)).containsKey(staffId))
            throw new ResourceNotFoundException("Staff member", staffId);
        LocalDate today = calendar.today();
        LocalDate from = fromText == null ? today.minusDays(7) : date(fromText);
        LocalDate to = toText == null ? today.plusDays(13) : date(toText);
        if (to.isBefore(from)) throw new BadRequestException("The end date can’t be before the start date.");
        if (from.plusDays(92).isBefore(to)) throw new BadRequestException("Choose at most 92 days.");

        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate lo = from.isBefore(monday) ? from : monday;
        LocalDate hi = to.isAfter(today.plusDays(13)) ? to : today.plusDays(13);
        Map<LocalDate, ShiftTimes> mine = new HashMap<>();
        shifts.forStaff(staffId, lo, hi).forEach(s -> mine.put(s.getDay(), s.times()));

        double week = 0;
        for (int i = 0; i < 7; i++) {
            ShiftTimes t = mine.get(monday.plusDays(i));
            if (t != null) week += t.hours();
        }
        int upcoming = 0;
        for (int i = 0; i < 14; i++) if (mine.containsKey(today.plusDays(i))) upcoming++;
        List<StaffShifts.Day> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) days.add(new StaffShifts.Day(d, mine.get(d)));
        return new StaffShifts(week, upcoming, days);
    }

    /* ---------- Building the week ---------- */

    private RosterView view(String hospitalId, LocalDate monday, Department dept) {
        List<LocalDate> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) days.add(monday.plusDays(i));
        List<Member> active = staff.activeMembers(hospitalId);
        List<Member> shown = dept == null ? active : active.stream().filter(m -> m.departments().contains(dept)).toList();
        // The day after the week too, for the rest check on Sunday night.
        Map<String, Shift> cells = byCell(shifts.between(hospitalId, monday, monday.plusDays(7)));

        Map<LocalDate, Map<String, ShiftTimes>> grid = new TreeMap<>();
        Map<LocalDate, Map<String, Integer>> coverage = new TreeMap<>();
        for (LocalDate d : days) {
            Map<String, ShiftTimes> row = new LinkedHashMap<>();
            Map<String, Integer> cover = new LinkedHashMap<>(Map.of("M", 0, "A", 0, "N", 0));
            for (Member m : shown) {
                Shift s = cells.get(key(d, m.id()));
                if (s == null) continue;
                ShiftTimes t = s.times();
                row.put(m.id(), t);
                cover.merge(t.band(), 1, Integer::sum);
            }
            grid.put(d, row);
            coverage.put(d, orderedBands(cover));
        }
        List<Person> people = shown.stream()
                .map(m -> new Person(m.id(), m.name(), m.title(), m.departments(), m.photo()))
                .toList();
        return new RosterView(monday, days, people, grid, coverage, warnings(monday, active, cells),
                ShiftTimes.Bands.PRESETS, null);
    }

    /** {@code rosterClashes} in core.ts, over the whole hospital whatever the department filter. */
    private static List<Warning> warnings(LocalDate monday, List<Member> active, Map<String, Shift> cells) {
        List<Warning> out = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate d = monday.plusDays(i);
            LocalDate n = d.plusDays(1);
            for (Member m : active) {
                Shift a = cells.get(key(d, m.id()));
                Shift b = cells.get(key(n, m.id()));
                if (a == null || b == null) continue;
                ShiftTimes ta = a.times();
                ShiftTimes tb = b.times();
                int rest = 1440 + tb.startMinutes() - (ta.startMinutes() + ta.minutes());
                if (rest < MIN_REST) {
                    String amount = rest <= 0 ? "no" : "only " + hours(rest) + " hours’";
                    out.add(new Warning("rest", n, m.id(), "%s gets %s rest between %s (%s) and %s (%s)"
                            .formatted(m.name(), amount, DAY.format(d), ta.label(), DAY.format(n), tb.label())));
                }
            }
            if (i == 6) continue;
            for (Department dept : COVERED) {
                for (String band : List.of("M", "A")) {
                    boolean anyone = active.stream().anyMatch(m -> m.departments().contains(dept)
                            && Optional.ofNullable(cells.get(key(d, m.id()))).map(s -> s.times().band())
                                    .filter(band::equals).isPresent());
                    if (!anyone) {
                        out.add(new Warning("gap", d, null, "No %s staff on %s %s shift, %s".formatted(
                                dept.label().toLowerCase(Locale.ROOT), band.equals("A") ? "an" : "a",
                                ShiftTimes.Bands.label(band).toLowerCase(Locale.ROOT), DAY.format(d))));
                    }
                }
            }
        }
        return out;
    }

    /* ---------- Applying changes ---------- */

    /** Saves, audits and collects who to tell, one notification per person at the end. */
    private final class Changes {
        private final String hospitalId;
        private final Map<String, Member> people;
        private final Map<String, List<String>> told = new LinkedHashMap<>();

        Changes(String hospitalId, Map<String, Member> people) {
            this.hospitalId = hospitalId;
            this.people = people;
        }

        void apply(Shift current, LocalDate day, String staffId, ShiftTimes times) {
            ShiftTimes before = current == null ? null : current.times();
            if (times == null && current == null) return;
            if (times != null && before != null && times.start().equals(before.start())
                    && times.end().equals(before.end())) return;
            if (times == null) {
                shifts.delete(current);
            } else if (current == null) {
                shifts.save(new Shift(ids.next(IdSequence.SHIFT), hospitalId, staffId, day, times.start(), times.end()));
            } else {
                current.set(times.start(), times.end());
            }
            Member m = people.get(staffId);
            audit.record(hospitalId, times == null ? "Shift removed" : "Shift set", ENTITY, day + ":" + staffId,
                    List.of(new FieldChange(m.name() + " on " + day, before == null ? "Off" : before.label(),
                            times == null ? "Off" : times.label())));
            told.computeIfAbsent(staffId, k -> new ArrayList<>())
                    .add(times == null ? "off on " + DAY.format(day) : DAY.format(day) + ", " + times.label());
        }

        void finish() {
            shifts.flush();
            String me = currentUser.find().map(u -> u.id()).orElse(null);
            told.forEach((staffId, what) -> {
                if (Objects.equals(staffId, me) || !people.get(staffId).active()) return;
                String text = what.size() == 1 ? "Your shift changed: " + what.getFirst()
                        : "Your shifts changed on " + what.size() + " days";
                notifier.toStaff(hospitalId, List.of(staffId), NotificationType.ROSTER, text,
                        NotificationLink.roster(), false);
            });
        }
    }

    /* ---------- Parsing ---------- */

    private ShiftTimes times(String start, String end) {
        if (!ShiftTimes.valid(start) || !ShiftTimes.valid(end)) throw new BadRequestException("Choose a start and end time.");
        if (start.equals(end)) throw new BadRequestException("The shift can’t start and end at the same time.");
        ShiftTimes t = ShiftTimes.of(start, end);
        if (t.minutes() > MAX_MINUTES) throw new BadRequestException("A shift can be at most 16 hours.");
        return t;
    }

    private LocalDate monday(String text, String field) {
        if (text == null || text.isBlank())
            return calendar.today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return date(text).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static LocalDate date(String text) {
        try {
            return LocalDate.parse(text == null ? "" : text.trim());
        } catch (DateTimeParseException e) {
            throw new BadRequestException("Use a date like 2026-12-21.");
        }
    }

    private static Department department(String text) {
        return Arrays.stream(Department.values()).filter(d -> d.label().equalsIgnoreCase(text.trim()))
                .findFirst().orElseThrow(() -> new BadRequestException("Choose a department from the list."));
    }

    private static Map<String, Shift> byCell(List<Shift> list) {
        Map<String, Shift> out = new HashMap<>();
        list.forEach(s -> out.put(key(s.getDay(), s.getStaffId()), s));
        return out;
    }

    private static String key(LocalDate day, String staffId) {
        return day + "|" + staffId;
    }

    private static Map<String, Integer> orderedBands(Map<String, Integer> cover) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String b : List.of("M", "A", "N")) out.put(b, cover.get(b));
        return out;
    }

    /** {@code Math.round(rest / 6) / 10} in core.ts: hours to one decimal, "7" not "7.0". */
    private static String hours(int minutes) {
        double h = Math.round(minutes / 6.0) / 10.0;
        return h == Math.floor(h) ? String.valueOf((long) h) : String.valueOf(h);
    }
}
