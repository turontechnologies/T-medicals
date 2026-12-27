package com.turontechnologies.tmedicals.modules.roster.service;

import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Band;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.OnDuty;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Person;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.StaffBrief;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardSource;
import com.turontechnologies.tmedicals.modules.roster.entity.Shift;
import com.turontechnologies.tmedicals.modules.roster.entity.ShiftTimes;
import com.turontechnologies.tmedicals.modules.roster.repository.ShiftRepository;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** "On duty today": everyone rostered today, by band then start time. Shown to all staff. */
@Component
@RequiredArgsConstructor
class RosterDashboard implements DashboardSource {

    private final ShiftRepository shifts;
    private final StaffDirectory staff;
    private final HospitalCalendar calendar;

    @Override
    public void contribute(DashboardParts parts, AuthenticatedUser me) {
        var today = calendar.today();
        List<Shift> list = shifts.between(me.hospitalId(), today, today);
        var members = staff.members(me.hospitalId(), list.stream().map(Shift::getStaffId).toList());
        record Row(StaffDirectory.Member who, ShiftTimes t) {}
        List<Row> rows = list.stream()
                .filter(s -> members.containsKey(s.getStaffId()) && members.get(s.getStaffId()).active())
                .map(s -> new Row(members.get(s.getStaffId()), s.times()))
                .sorted(Comparator.comparing((Row r) -> r.t().start()).thenComparing(r -> r.who().name()))
                .toList();
        List<Band> bands = new ArrayList<>();
        for (String band : List.of("M", "A", "N")) {
            List<Person> people = rows.stream().filter(r -> r.t().band().equals(band))
                    .map(r -> new Person(new StaffBrief(r.who().id(), r.who().name(), r.who().title(), r.who().photo()),
                            r.t().start(), r.t().end(), r.t().label()))
                    .toList();
            if (!people.isEmpty()) bands.add(new Band(band, ShiftTimes.Bands.label(band), people));
        }
        parts.onDuty(new OnDuty(rows.size(), bands));
    }
}
