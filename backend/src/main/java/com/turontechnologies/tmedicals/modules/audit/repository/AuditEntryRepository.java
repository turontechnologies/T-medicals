package com.turontechnologies.tmedicals.modules.audit.repository;

import com.turontechnologies.tmedicals.modules.audit.entity.AuditEntry;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Deliberately not a JpaRepository: audit rows can be added and read, never changed or deleted. */
public interface AuditEntryRepository extends Repository<AuditEntry, String> {

    AuditEntry save(AuditEntry entry);

    List<AuditEntry> findByEntityAndEntityIdOrderByAtDesc(String entity, String entityId);

    Page<AuditEntry> findByHospitalIdAndPatientId(String hospitalId, String patientId, Pageable page);
}
