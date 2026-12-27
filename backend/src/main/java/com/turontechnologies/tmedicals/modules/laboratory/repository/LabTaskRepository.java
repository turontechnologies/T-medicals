package com.turontechnologies.tmedicals.modules.laboratory.repository;

import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTask;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface LabTaskRepository extends JpaRepository<LabTask, String>, JpaSpecificationExecutor<LabTask> {

    Optional<LabTask> findByIdAndHospitalId(String id, String hospitalId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from LabTask t where t.id = :id and t.hospitalId = :hospitalId")
    Optional<LabTask> lock(String id, String hospitalId);

    List<LabTask> findByHospitalIdAndPatientIdOrderByCreatedAtDesc(String hospitalId, String patientId);

    /** Completed requests for one doctor since a time, latest first: the "Results ready" callout. */
    @Query("""
            select t from LabTask t
            where t.hospitalId = :hospitalId and t.doctorId = :doctorId
              and t.status = com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus.COMPLETED
              and t.completedAt >= :since
            order by t.completedAt desc""")
    List<LabTask> completedFor(String hospitalId, String doctorId, Instant since, Pageable page);
}
