package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.exception.BadRequestException;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.billing.service.PlatformRevenue;
import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import com.turontechnologies.tmedicals.modules.hospital.service.PlatformHospitalService;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformDashboard;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformDashboard.HospitalName;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformDashboard.HospitalRevenue;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformDashboard.Hospitals;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformDashboard.Patients;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Story SA-01. The rules follow {@code AdminDashboard} in admin.tsx. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformDashboardService {

    static final int TOP_HOSPITALS = 6;

    private final PlatformHospitalService hospitals;
    private final PatientLookup patients;
    private final PlatformRevenue revenue;
    private final CommissionService commission;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;

    public PlatformDashboard get(String revenuePeriod) {
        currentUser.requirePlatform(PlatformArea.DASHBOARD, 1, "view the dashboard");
        String period = revenuePeriod == null ? "month" : revenuePeriod;
        LocalDate today = calendar.today();
        Instant monthStart = calendar.startOf(today.withDayOfMonth(1));
        Instant from = switch (period) {
            case "month" -> monthStart;
            case "year" -> calendar.startOf(today.withDayOfYear(1));
            case "all" -> Instant.EPOCH;
            default -> throw new BadRequestException("Choose month, year or all.");
        };

        var counts = hospitals.statusCounts();
        long registered = counts.values().stream().mapToLong(Long::longValue).sum();
        long active = counts.get(HospitalStatus.ACTIVE);
        int activePercent = (int) Math.round(active * 100.0 / Math.max(1, registered));
        Hospitals summary = new Hospitals(registered, active, counts.get(HospitalStatus.PENDING),
                counts.get(HospitalStatus.SUSPENDED), activePercent);

        List<HospitalName> pending = hospitals.pending().stream()
                .map(h -> new HospitalName(h.getId(), h.getName()))
                .toList();

        long[] patientCounts = patients.platformCounts(calendar.startOf(today));

        var all = hospitals.all();
        var monthFees = revenue.byHospital(monthStart);
        var periodFees = period.equals("month") ? monthFees : revenue.byHospital(from);
        List<HospitalRevenue> byHospital = all.stream()
                .map(h -> new HospitalRevenue(h.getId(), h.getName(), h.getCode(), periodFees.getOrDefault(h.getId(), 0L)))
                .sorted(Comparator.comparingLong(HospitalRevenue::value).reversed())
                .toList();

        return new PlatformDashboard(summary, pending, new Patients(patientCounts[0], patientCounts[1]),
                monthFees.values().stream().mapToLong(Long::longValue).sum(), commission.text(), period, byHospital,
                hospitals.firstRows(TOP_HOSPITALS));
    }
}
