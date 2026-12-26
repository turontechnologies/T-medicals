package com.turontechnologies.tmedicals.modules.pharmacy.service;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService.ActedOn;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTask;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PrescriptionItem;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.PharmacyTaskRepository;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffWork;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffWork.Stat;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.service.StaffWorkSource;
import com.turontechnologies.tmedicals.security.Module;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** A pharmacist's Work tab: prescriptions they handed drugs over on, most recent first. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class PharmacyStaffWork implements StaffWorkSource {

    private static final List<String> ACTIONS = List.of("Drugs dispensed");

    private final AuditService audit;
    private final PharmacyTaskRepository tasks;
    private final PatientLookup patients;
    private final HospitalCalendar calendar;

    record Row(String id, PatientRef patient, List<String> drugs, Instant at, PharmacyTaskStatus status) {}

    @Override
    public int order() {
        return 20;
    }

    @Override
    public boolean covers(Map<Module, Integer> perms, Set<Department> departments) {
        return perms.getOrDefault(Module.PHARMACY, 0) >= 2;
    }

    @Override
    public StaffWork work(String hospitalId, String staffId, int page, int size) {
        var today = calendar.range(calendar.today(), calendar.today());
        Page<ActedOn> acted = audit.actedOn(hospitalId, staffId, ACTIONS, page, size);
        Map<String, PharmacyTask> byId = tasks.findAllById(acted.map(ActedOn::entityId).toList()).stream()
                .collect(Collectors.toMap(PharmacyTask::getId, Function.identity()));
        var cards = patients.cards(byId.values().stream().map(PharmacyTask::getPatientId).toList());
        Page<Row> rows = acted.map(a -> {
            PharmacyTask t = byId.get(a.entityId());
            return t == null ? null : new Row(t.getId(), PatientRef.of(cards.get(t.getPatientId()), calendar),
                    t.getItems().stream().map(PrescriptionItem::name).toList(), a.lastAt(), t.getStatus());
        });
        return new StaffWork("dispensings", "Prescriptions dispensed", List.of(
                new Stat("Dispensed today", audit.countRecords(hospitalId, staffId, ACTIONS, today.from(), today.to())),
                new Stat("All time", acted.getTotalElements())),
                PageResponse.from(rows));
    }
}
