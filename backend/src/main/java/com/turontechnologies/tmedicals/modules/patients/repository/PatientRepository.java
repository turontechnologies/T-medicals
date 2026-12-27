package com.turontechnologies.tmedicals.modules.patients.repository;

import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface PatientRepository extends JpaRepository<Patient, String>, JpaSpecificationExecutor<Patient> {

    /** The only way to load a patient for a hospital user: another hospital's patient is "not found". */
    Optional<Patient> findByIdAndHospitalId(String id, String hospitalId);

    /** Same phone number and same name (ignoring case) at the same hospital. */
    @Query("""
            select p.id from Patient p
            where p.hospitalId = :hospitalId and p.phoneDigits = :phoneDigits and lower(p.name) = :lowerName
            """)
    Optional<String> findDuplicate(String hospitalId, String phoneDigits, String lowerName);

    long countByCreatedAtGreaterThanEqual(java.time.Instant from);
}
