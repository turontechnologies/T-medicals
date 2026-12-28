package com.turontechnologies.tmedicals.modules.consultations.service;

import com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus;
import com.turontechnologies.tmedicals.modules.consultations.repository.ConsultationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Counts other modules show. The caller checks access. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConsultationStats {

    private final ConsultationRepository consultations;

    public long completed(String hospitalId) {
        return consultations.countByHospitalIdAndStatus(hospitalId, ConsultationStatus.COMPLETED);
    }

    /** Completed consultations per hospital, for the platform hospitals list (contract §16.2). */
    public java.util.Map<String, Long> completedByHospital(java.util.Collection<String> hospitalIds) {
        if (hospitalIds.isEmpty()) return java.util.Map.of();
        java.util.Map<String, Long> counts = new java.util.HashMap<>();
        consultations.countByHospital(hospitalIds, ConsultationStatus.COMPLETED)
                .forEach(c -> counts.put(c.getHospitalId(), c.getTotal()));
        return counts;
    }
}
