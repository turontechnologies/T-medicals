package com.turontechnologies.tmedicals.modules.billing.service;

import static com.turontechnologies.tmedicals.modules.billing.service.Money.naira;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService.ActedOn;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionStatus;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.billing.repository.PaymentTransactionRepository;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffWork;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffWork.Stat;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.service.StaffWorkSource;
import com.turontechnologies.tmedicals.security.Module;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Everyone else's Work tab: the patients they registered, and the money they took today. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class RegistrationStaffWork implements StaffWorkSource {

    private static final List<String> ACTIONS = List.of("Patient registered");

    private final AuditService audit;
    private final PatientLookup patients;
    private final PaymentTransactionRepository transactions;
    private final HospitalCalendar calendar;

    record Row(String id, PatientRef patient, Instant at, PatientStatus status) {}

    @Override
    public int order() {
        return 100;
    }

    @Override
    public boolean covers(Map<Module, Integer> perms, Set<Department> departments) {
        return true;
    }

    @Override
    public StaffWork work(String hospitalId, String staffId, int page, int size) {
        var today = calendar.range(calendar.today(), calendar.today());
        Page<ActedOn> acted = audit.actedOn(hospitalId, staffId, ACTIONS, page, size);
        var cards = patients.cards(acted.map(ActedOn::entityId).toList());
        Page<Row> rows = acted.map(a -> {
            var p = cards.get(a.entityId());
            return p == null ? null : new Row(p.id(), PatientRef.of(p, calendar), a.lastAt(), p.status());
        });
        TransactionStatus ok = TransactionStatus.SUCCESSFUL;
        return new StaffWork("registrations", "Patients registered", List.of(
                new Stat("Registered today", audit.countRecords(hospitalId, staffId, ACTIONS, today.from(), today.to())),
                new Stat("Payments taken today",
                        transactions.countRecordedBy(hospitalId, staffId, ok, today.from(), today.to())),
                new Stat("Collected today", naira(transactions.sumRecordedBy(hospitalId, staffId, ok,
                        TransactionType.PAYMENT, today.from(), today.to())))),
                PageResponse.from(rows));
    }
}
