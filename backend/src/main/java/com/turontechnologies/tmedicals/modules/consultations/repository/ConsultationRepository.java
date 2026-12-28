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

    /* ---------- A doctor's Work tab (contract §11.6) ---------- */

    @Query(value = """
            select c from Consultation c where c.hospitalId = :hospitalId and c.doctorId = :doctorId
            and c.status <> :left order by coalesce(c.completedAt, c.bookedAt) desc, c.id desc
            """, countQuery = """
            select count(c) from Consultation c where c.hospitalId = :hospitalId and c.doctorId = :doctorId
            and c.status <> :left
            """)
    org.springframework.data.domain.Page<Consultation> seenBy(String hospitalId, String doctorId,
            ConsultationStatus left, org.springframework.data.domain.Pageable page);

    @Query("""
            select count(c) from Consultation c where c.hospitalId = :hospitalId and c.doctorId = :doctorId
            and c.status = :status and c.completedAt >= :from and c.completedAt < :to
            """)
    long completedBetween(String hospitalId, String doctorId, ConsultationStatus status, java.time.Instant from,
            java.time.Instant to);

    long countByHospitalIdAndDoctorIdAndStatus(String hospitalId, String doctorId, ConsultationStatus status);

    @Query("""
            select count(distinct c.patientId) from Consultation c where c.hospitalId = :hospitalId
            and c.doctorId = :doctorId and c.status <> :left
            """)
    long patientsSeen(String hospitalId, String doctorId, ConsultationStatus left);

    long countByHospitalIdAndStatus(String hospitalId,
            com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus status);

    interface HospitalCount {
        String getHospitalId();

        long getTotal();
    }

    @org.springframework.data.jpa.repository.Query("""
            select c.hospitalId as hospitalId, count(c) as total from Consultation c
            where c.hospitalId in :ids and c.status = :status group by c.hospitalId
            """)
    java.util.List<HospitalCount> countByHospital(java.util.Collection<String> ids,
            com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus status);
}
