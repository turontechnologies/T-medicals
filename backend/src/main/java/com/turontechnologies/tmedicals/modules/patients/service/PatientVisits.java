package com.turontechnologies.tmedicals.modules.patients.service;

import com.turontechnologies.tmedicals.modules.patients.repository.PatientRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Keeps a patient's last visit date. Called by consultations, in their transaction. */
@Service
@RequiredArgsConstructor
public class PatientVisits {

    private final PatientRepository patients;

    @Transactional(propagation = Propagation.MANDATORY)
    public void visited(String patientId, Instant at) {
        patients.findById(patientId).ifPresent(p -> {
            if (p.getLastVisitAt() == null || p.getLastVisitAt().isBefore(at)) p.setLastVisitAt(at);
        });
    }
}
