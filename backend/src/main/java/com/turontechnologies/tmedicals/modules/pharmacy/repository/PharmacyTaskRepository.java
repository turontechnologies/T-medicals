package com.turontechnologies.tmedicals.modules.pharmacy.repository;

import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTask;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PharmacyTaskRepository
        extends JpaRepository<PharmacyTask, String>, JpaSpecificationExecutor<PharmacyTask> {

    Optional<PharmacyTask> findByIdAndHospitalId(String id, String hospitalId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PharmacyTask t where t.id = :id and t.hospitalId = :hospitalId")
    Optional<PharmacyTask> lock(String id, String hospitalId);

    List<PharmacyTask> findByHospitalIdAndPatientIdOrderByCreatedAtDesc(String hospitalId, String patientId);
}
