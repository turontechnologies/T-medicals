package com.turontechnologies.tmedicals.modules.hospital.repository;

import com.turontechnologies.tmedicals.modules.hospital.entity.Hospital;
import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface HospitalRepository extends JpaRepository<Hospital, String> {

    boolean existsByCode(String code);

    /** Checked on every staff request, so it avoids loading the whole row with its logo. */
    @Query("select h.status from Hospital h where h.id = :id")
    Optional<HospitalStatus> findStatus(String id);

    /** {@code q} is a lower-case LIKE pattern, already escaped with '!'. */
    @Query("""
            select h from Hospital h
            where (:status is null or h.status = :status)
              and (lower(h.name) like :q escape '!' or lower(h.code) like :q escape '!'
                   or lower(h.city) like :q escape '!' or lower(h.state) like :q escape '!')
            """)
    Page<Hospital> search(String q, HospitalStatus status, Pageable page);

    /** How many hospitals are in each status (platform dashboard, contract §16.1). */
    @Query("select h.status as status, count(h) as total from Hospital h group by h.status")
    java.util.List<StatusCount> statusCounts();

    java.util.List<Hospital> findByStatus(HospitalStatus status, org.springframework.data.domain.Sort sort);

    interface StatusCount {
        HospitalStatus getStatus();

        long getTotal();
    }
}
