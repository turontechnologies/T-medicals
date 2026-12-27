package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.audit.service.PlatformActivity;
import com.turontechnologies.tmedicals.modules.billing.dto.TransactionResponse;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.service.PlatformTransactions;
import com.turontechnologies.tmedicals.modules.consultations.service.ConsultationStats;
import com.turontechnologies.tmedicals.modules.hospital.service.PlatformHospitalService;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import com.turontechnologies.tmedicals.modules.patients.service.PlatformPatients;
import com.turontechnologies.tmedicals.modules.platform.dto.HospitalOverview;
import com.turontechnologies.tmedicals.modules.staff.service.PlatformStaff;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The tabs of the platform hospital page (contract §16.3, story SA-03). The rules follow the Tab* screens in admin.tsx. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformHospitalTabs {

    private final PlatformHospitalService hospitals;
    private final PlatformPatients patients;
    private final PlatformStaff staff;
    private final ConsultationStats consultations;
    private final PlatformTransactions transactions;
    private final PlatformActivity activity;
    private final CommissionService commission;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;

    public HospitalOverview overview(String hospitalId) {
        currentUser.requirePlatform(PlatformArea.HOSPITALS, 1, "view hospitals");
        hospitals.requireExists(hospitalId);
        Instant monthStart = calendar.startOf(calendar.today().withDayOfMonth(1));

        var p = patients.statusCounts(hospitalId);
        long patientTotal = p.values().stream().mapToLong(Long::longValue).sum();
        var s = staff.summary(hospitalId);
        var money = transactions.summary(hospitalId, monthStart);
        var log = activity.summary(hospitalId, monthStart);
        return new HospitalOverview(
                new HospitalOverview.Details(patientTotal, s.active(), consultations.completed(hospitalId),
                        money.collectedThisMonth()),
                new HospitalOverview.Patients(patientTotal, p.get(PatientStatus.ACTIVE),
                        p.get(PatientStatus.PENDING_PAYMENT), p.get(PatientStatus.SUSPENDED)),
                new HospitalOverview.Staff(s.total(), s.activeAccounts(), s.doctors(), s.invitedOrDisabled()),
                new HospitalOverview.Transactions(money.collectedThisMonth(), money.collectedAllTime(),
                        money.commissionThisMonth(), money.refundsThisMonth(), commission.text()),
                new HospitalOverview.Activity(log.eventsThisMonth(), log.lastActivityAt(), log.peopleActiveThisMonth(),
                        log.recordViewsByTMedical()));
    }

    public PageResponse<PlatformPatients.Row> patients(String hospitalId, String q, PatientStatus status, int page,
            int size) {
        currentUser.requirePlatform(PlatformArea.PATIENTS, 1, "view patients");
        hospitals.requireExists(hospitalId);
        return PageResponse.from(patients.list(hospitalId, q, status, pageable(page, size, Sort.by("name", "id"))));
    }

    public PageResponse<PlatformStaff.Row> staff(String hospitalId, String q, int page, int size) {
        currentUser.requirePlatform(PlatformArea.HOSPITALS, 1, "view hospitals");
        hospitals.requireExists(hospitalId);
        return PageResponse.from(staff.list(hospitalId, q, pageable(page, size, Sort.by("name", "id"))));
    }

    public PageResponse<TransactionResponse> transactions(String hospitalId, String q, String billId,
            PaymentMethod method, int page, int size) {
        currentUser.requirePlatform(PlatformArea.FINANCE, 1, "view transactions");
        hospitals.requireExists(hospitalId);
        return PageResponse.from(transactions.list(hospitalId, q, billId, method,
                pageable(page, size, Sort.by(Sort.Order.desc("at"), Sort.Order.desc("id")))));
    }

    public PageResponse<AuditEntryResponse> audit(String hospitalId, String q, int page, int size) {
        currentUser.requirePlatform(PlatformArea.HOSPITALS, 1, "view hospitals");
        hospitals.requireExists(hospitalId);
        return PageResponse.from(activity.list(hospitalId, q, pageable(page, size, Sort.unsorted())));
    }

    private static PageRequest pageable(int page, int size, Sort sort) {
        return PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), sort);
    }
}
