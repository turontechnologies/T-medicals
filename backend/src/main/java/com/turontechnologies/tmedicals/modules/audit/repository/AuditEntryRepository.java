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

    /** What one person did, newest first (staff Activity tab). */
    Page<AuditEntry> findByHospitalIdAndById(String hospitalId, String byId, Pageable page);

    /** The records this person acted on with these actions, most recent first. */
    @org.springframework.data.jpa.repository.Query(value = """
            select e.entityId as entityId, max(e.at) as lastAt from AuditEntry e
            where e.hospitalId = :hospitalId and e.byId = :byId and e.action in :actions
            group by e.entityId order by max(e.at) desc
            """, countQuery = """
            select count(distinct e.entityId) from AuditEntry e
            where e.hospitalId = :hospitalId and e.byId = :byId and e.action in :actions
            """)
    Page<ActedOn> actedOn(String hospitalId, String byId, java.util.Collection<String> actions, Pageable page);

    @org.springframework.data.jpa.repository.Query("""
            select count(e) from AuditEntry e where e.hospitalId = :hospitalId and e.byId = :byId
            and e.action in :actions and e.at >= :from and e.at < :to
            """)
    long countActions(String hospitalId, String byId, java.util.Collection<String> actions, java.time.Instant from,
            java.time.Instant to);

    @org.springframework.data.jpa.repository.Query("""
            select count(distinct e.entityId) from AuditEntry e where e.hospitalId = :hospitalId and e.byId = :byId
            and e.action in :actions and e.at >= :from and e.at < :to
            """)
    long countRecords(String hospitalId, String byId, java.util.Collection<String> actions, java.time.Instant from,
            java.time.Instant to);

    /** The dashboard's recent activity: leaves out bill creation and record views (contract §4.1). */
    @org.springframework.data.jpa.repository.Query("""
            select e from AuditEntry e where e.hospitalId = :hospitalId
            and e.action not like '%Bill created%' and e.action not like '%Viewed%'
            order by e.at desc, e.id desc
            """)
    List<AuditEntry> recent(String hospitalId, Pageable page);

    interface ActedOn {
        String getEntityId();

        java.time.Instant getLastAt();
    }

    /* ---------- Activity tab of the platform hospital page (contract §16.3) ---------- */

    long countByHospitalIdAndAtGreaterThanEqual(String hospitalId, java.time.Instant from);

    @org.springframework.data.jpa.repository.Query("select max(e.at) from AuditEntry e where e.hospitalId = :hospitalId")
    java.time.Instant lastAt(String hospitalId);

    @org.springframework.data.jpa.repository.Query(
            "select count(distinct e.byId) from AuditEntry e where e.hospitalId = :hospitalId and e.at >= :from")
    long peopleSince(String hospitalId, java.time.Instant from);

    long countByHospitalIdAndActionContaining(String hospitalId, String text);
}
