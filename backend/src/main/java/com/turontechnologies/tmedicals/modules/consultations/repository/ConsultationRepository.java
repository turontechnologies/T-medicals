package com.turontechnologies.tmedicals.modules.consultations.repository;

import com.turontechnologies.tmedicals.modules.consultations.entity.Consultation;
import com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ConsultationRepository
        extends JpaRepository<Consultation, String>, JpaSpecificationExecutor<Consultation> {

    Optional<Consultation> findByIdAndHospitalId(String id, String hospitalId);

    /** Every change to a consultation locks it first, so two doctors can't both start it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Consultation c where c.id = :id and c.hospitalId = :hospitalId")
    Optional<Consultation> lock(String id, String hospitalId);

    Optional<Consultation> findFirstByPatientIdAndStatusIn(String patientId, Collection<ConsultationStatus> statuses);

    List<Consultation> findByHospitalIdAndPatientIdAndStatusOrderByCompletedAtDesc(
            String hospitalId, String patientId, ConsultationStatus status);
}
