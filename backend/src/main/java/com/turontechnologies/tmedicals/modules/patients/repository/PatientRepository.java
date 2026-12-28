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

    /** Patients at one hospital in each status (platform hospital page, contract §16.3). */
    @org.springframework.data.jpa.repository.Query(
            "select p.status as status, count(p) as total from Patient p where p.hospitalId = :hospitalId group by p.status")
    java.util.List<StatusCount> statusCounts(String hospitalId);

    interface StatusCount {
        com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus getStatus();

        long getTotal();
    }

    interface HospitalCount {
        String getHospitalId();

        long getTotal();
    }

    @Query("select p.hospitalId as hospitalId, count(p) as total from Patient p where p.hospitalId in :ids group by p.hospitalId")
    java.util.List<HospitalCount> countByHospital(java.util.Collection<String> ids);
}
