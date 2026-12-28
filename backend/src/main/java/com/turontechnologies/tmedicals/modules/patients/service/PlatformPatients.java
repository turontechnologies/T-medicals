package com.turontechnologies.tmedicals.modules.patients.service;

import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientRepository;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientSpecs;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A hospital's patients as Super Admins see them: list facts only, no clinical data. The caller checks access. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformPatients {

    private final PatientRepository patients;
    private final HospitalCalendar calendar;

    /** {@code registeredAt} falls back to when the record was made, for patients whose fee isn't paid yet. */
    public record Row(String id, String name, String photo, String sex, int age, String phone, Instant registeredAt,
            PatientStatus status) {}

    public Page<Row> list(String hospitalId, String q, PatientStatus status, Pageable pageable) {
        return patients.findAll(Specs.all(PatientSpecs.inHospital(hospitalId), PatientSpecs.matching(q),
                        status == null ? null : PatientSpecs.status(status)), pageable)
                .map(this::row);
    }

    public Map<PatientStatus, Long> statusCounts(String hospitalId) {
        Map<PatientStatus, Long> counts = new EnumMap<>(PatientStatus.class);
        for (PatientStatus s : PatientStatus.values()) counts.put(s, 0L);
        patients.statusCounts(hospitalId).forEach(c -> counts.put(c.getStatus(), c.getTotal()));
        return counts;
    }

    private Row row(Patient p) {
        return new Row(p.getId(), p.getName(), p.getPhoto(), p.getSex(), calendar.age(p.getDob()), p.getPhone(),
                p.getRegisteredAt() != null ? p.getRegisteredAt() : p.getCreatedAt(), p.getStatus());
    }

    /** Patients per hospital, for the platform hospitals list (contract §16.2). Missing hospitals have none. */
    public Map<String, Long> countByHospital(java.util.Collection<String> hospitalIds) {
        if (hospitalIds.isEmpty()) return Map.of();
        Map<String, Long> counts = new java.util.HashMap<>();
        patients.countByHospital(hospitalIds).forEach(c -> counts.put(c.getHospitalId(), c.getTotal()));
        return counts;
    }
}
