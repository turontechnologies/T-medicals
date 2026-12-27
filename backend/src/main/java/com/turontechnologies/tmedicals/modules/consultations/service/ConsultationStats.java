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
}
