package com.turontechnologies.tmedicals.modules.laboratory.service;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService.ActedOn;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTask;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTestOrder;
import com.turontechnologies.tmedicals.modules.laboratory.repository.LabTaskRepository;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientRef;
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
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** A lab scientist's Work tab: requests they entered results on, most recent first. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class LabStaffWork implements StaffWorkSource {

    private static final List<String> RESULTS = List.of("Lab result recorded", "Lab result corrected");

    private final AuditService audit;
    private final LabTaskRepository tasks;
    private final PatientLookup patients;
    private final HospitalCalendar calendar;

    record Row(String id, PatientRef patient, List<String> tests, Instant at, LabTaskStatus status) {}

    @Override
    public int order() {
        return 30;
    }

    @Override
    public boolean covers(Map<Module, Integer> perms, Set<Department> departments) {
        return perms.getOrDefault(Module.LABORATORY, 0) >= 2;
    }

    @Override
    public StaffWork work(String hospitalId, String staffId, int page, int size) {
        var today = calendar.range(calendar.today(), calendar.today());
        Page<ActedOn> acted = audit.actedOn(hospitalId, staffId, RESULTS, page, size);
        Map<String, LabTask> byId = tasks.findAllById(acted.map(ActedOn::entityId).toList()).stream()
                .collect(Collectors.toMap(LabTask::getId, Function.identity()));
        var cards = patients.cards(byId.values().stream().map(LabTask::getPatientId).toList());
        Page<Row> rows = acted.map(a -> {
            LabTask t = byId.get(a.entityId());
            return t == null ? null : new Row(t.getId(), PatientRef.of(cards.get(t.getPatientId()), calendar),
                    t.getTests().stream().map(LabTestOrder::name).toList(), a.lastAt(), t.getStatus());
        });
        return new StaffWork("labResults", "Lab requests processed", List.of(
                new Stat("Results today", audit.countActions(hospitalId, staffId, List.of("Lab result recorded"),
                        today.from(), today.to())),
                new Stat("Requests all time", acted.getTotalElements())),
                PageResponse.from(rows));
    }
}
