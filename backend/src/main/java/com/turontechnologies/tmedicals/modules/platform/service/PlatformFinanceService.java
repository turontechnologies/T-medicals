package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.time.ChartBuckets;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.billing.service.PlatformRevenue;
import com.turontechnologies.tmedicals.modules.hospital.entity.Hospital;
import com.turontechnologies.tmedicals.modules.hospital.service.PlatformHospitalService;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.HospitalRow;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Kpis;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Point;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Series;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Summary;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Top;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Platform finance (contract §16.5, story SA-06). The rules follow the Finance screen in admin.tsx. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformFinanceService {

    private final PlatformHospitalService hospitals;
    private final PlatformRevenue revenue;
    private final CommissionService commission;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;

    public Summary summary() {
        currentUser.requirePlatform(PlatformArea.FINANCE, 1, "view finance");
        LocalDate today = calendar.today();
        Map<String, Long> month = revenue.byHospital(calendar.startOf(today.withDayOfMonth(1)));
        Map<String, Long> year = revenue.byHospital(calendar.startOf(today.withDayOfYear(1)));
        Map<String, Long> ever = revenue.byHospital(Instant.EPOCH);
        Map<String, Long> collected = revenue.collectedByHospital(calendar.startOf(today.withDayOfMonth(1)));

        List<HospitalRow> rows = hospitals.all().stream()
                .map(h -> new HospitalRow(hospital(h), collected.getOrDefault(h.getId(), 0L),
                        month.getOrDefault(h.getId(), 0L), year.getOrDefault(h.getId(), 0L),
                        ever.getOrDefault(h.getId(), 0L)))
                .toList();
        Kpis kpis = new Kpis(sum(rows, HospitalRow::month), sum(rows, HospitalRow::year), sum(rows, HospitalRow::allTime),
                sum(rows, HospitalRow::collectedThisMonth));
        List<Top> top = rows.stream()
                .sorted(Comparator.comparingLong(HospitalRow::year).reversed())
                .map(r -> new Top(r.hospital().id(), r.hospital().code(), r.hospital().name(), r.year()))
                .toList();
        return new Summary(commission.longText(), kpis, rows, top);
    }

    /** Commission per day, week or month, net of refunds. */
    public Series series(String granularity) {
        currentUser.requirePlatform(PlatformArea.FINANCE, 1, "view finance");
        String g = granularity == null ? "monthly" : granularity;
        List<Point> points = ChartBuckets.of(g, calendar.today()).stream()
                .map(b -> {
                    var range = calendar.range(b.from(), b.to());
                    return new Point(b.label(), b.tip(), b.from(), b.to(), revenue.between(range.from(), range.to()));
                })
                .toList();
        return new Series(g, points);
    }

    /** Every successful transaction in the dates (both optional), with the hospital's name. */
    public record ExportRow(PlatformRevenue.ExportRow tx, String hospitalName) {}

    public List<ExportRow> export(LocalDate from, LocalDate to, Pageable firstRows) {
        currentUser.requirePlatform(PlatformArea.FINANCE, 2, "export finance");
        var range = calendar.range(from, to);
        Map<String, String> names = hospitals.all().stream().collect(Collectors.toMap(Hospital::getId, Hospital::getName));
        return revenue.export(range.from(), range.to(), firstRows).stream()
                .map(t -> new ExportRow(t, names.getOrDefault(t.hospitalId(), t.hospitalId())))
                .toList();
    }

    private static com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Hospital hospital(Hospital h) {
        return new com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Hospital(h.getId(), h.getName(), h.getCode(), h.getLogo(),
                h.getStatus());
    }

    private static long sum(List<HospitalRow> rows, java.util.function.ToLongFunction<HospitalRow> f) {
        return rows.stream().mapToLong(f).sum();
    }
}
