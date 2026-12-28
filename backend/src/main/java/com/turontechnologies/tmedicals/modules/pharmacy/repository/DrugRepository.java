package com.turontechnologies.tmedicals.modules.pharmacy.repository;

import com.turontechnologies.tmedicals.modules.pharmacy.entity.Drug;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DrugRepository extends JpaRepository<Drug, String>, JpaSpecificationExecutor<Drug> {

    Optional<Drug> findByIdAndHospitalId(String id, String hospitalId);

    List<Drug> findByHospitalIdAndIdIn(String hospitalId, Collection<String> ids);

    /** Stock changes lock the rows, in id order so two dispensings can't deadlock. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Drug d where d.hospitalId = :hospitalId and d.id in :ids order by d.id")
    List<Drug> lock(String hospitalId, Collection<String> ids);

    @Query("select count(d) > 0 from Drug d where d.hospitalId = :hospitalId and lower(d.name) = lower(:name) and d.id <> :exceptId")
    boolean nameTaken(String hospitalId, String name, String exceptId);

    @Query("select distinct d.category from Drug d where d.hospitalId = :hospitalId order by d.category")
    List<String> categories(String hospitalId);

    /** What the stock on hand is worth at today's prices, leaving out expired drugs (contract §7.10). */
    @Query("""
            select coalesce(sum(cast(d.qty as long) * d.price), 0) from Drug d
            where d.hospitalId = :hospitalId and d.qty > 0 and (d.expiry is null or d.expiry >= :today)
            """)
    long stockValue(String hospitalId, java.time.LocalDate today);
}
