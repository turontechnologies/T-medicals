package com.turontechnologies.tmedicals.modules.consultations.service;

import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.consultations.entity.Consultation;
import com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus;
import com.turontechnologies.tmedicals.modules.consultations.repository.ConsultationRepository;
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
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** A doctor's Work tab: the consultations booked with them, latest first. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ConsultationStaffWork implements StaffWorkSource {

    private final ConsultationRepository consultations;
    private final PatientLookup patients;
    private final HospitalCalendar calendar;

    record Row(String id, PatientRef patient, Instant at, String diagnosis, ConsultationStatus status) {}

    @Override
    public int order() {
        return 10;
    }

    @Override
    public boolean covers(Map<Module, Integer> perms, Set<Department> departments) {
        return perms.getOrDefault(Module.CONSULTATION, 0) >= 3 && departments.contains(Department.CONSULTATION);
    }

    @Override
    public StaffWork work(String hospitalId, String staffId, int page, int size) {
        var today = calendar.range(calendar.today(), calendar.today());
        ConsultationStatus left = ConsultationStatus.AWAITING_PAYMENT;
        Page<Consultation> rows = consultations.seenBy(hospitalId, staffId, left, PageRequest.of(page, size));
        var cards = patients.cards(rows.map(Consultation::getPatientId).toList());
        Page<Row> out = rows.map(c -> new Row(c.getId(), PatientRef.of(cards.get(c.getPatientId()), calendar),
                c.getCompletedAt() != null ? c.getCompletedAt() : c.getBookedAt(), c.getDiagnosis(), c.getStatus()));
        return new StaffWork("consultations", "Consultations", List.of(
                new Stat("Seen today", consultations.completedBetween(hospitalId, staffId, ConsultationStatus.COMPLETED,
                        today.from(), today.to())),
                new Stat("Waiting now",
                        consultations.countByHospitalIdAndDoctorIdAndStatus(hospitalId, staffId, ConsultationStatus.WAITING)),
                new Stat("Patients all time", consultations.patientsSeen(hospitalId, staffId, left))),
                PageResponse.from(out));
    }
}
