package com.turontechnologies.tmedicals.modules.patients.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Money held for a patient, such as a paid lab test that couldn't be done. Called in the caller's transaction. */
@Service
@RequiredArgsConstructor
public class PatientCredit {

    private final PatientRepository patients;
    private final AuditService audit;

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String patientId, long amount, String reason) {
        if (amount <= 0) return;
        patients.findById(patientId).ifPresent(p -> {
            long before = p.getCredit();
            p.addCredit(amount);
            audit.recordForPatient(p.getHospitalId(), p.getId(), "Credit added", "Patient", p.getId(),
                    List.of(new FieldChange("Credit", before, p.getCredit()), new FieldChange("Reason", null, reason)));
        });
    }
}
