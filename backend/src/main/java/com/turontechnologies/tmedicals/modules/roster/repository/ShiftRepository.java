package com.turontechnologies.tmedicals.modules.roster.repository;

import com.turontechnologies.tmedicals.modules.roster.entity.Shift;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;

public interface ShiftRepository extends JpaRepository<Shift, String> {

    /** Shifts in [from, to], both included. */
    @Query("select s from Shift s where s.hospitalId = :hospitalId and s.day between :from and :to")
    List<Shift> between(String hospitalId, LocalDate from, LocalDate to);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shift s where s.hospitalId = :hospitalId and s.day between :from and :to")
    List<Shift> lockBetween(String hospitalId, LocalDate from, LocalDate to);

    @Query("select s from Shift s where s.staffId = :staffId and s.day between :from and :to order by s.day")
    List<Shift> forStaff(String staffId, LocalDate from, LocalDate to);

    @Query("select s from Shift s where s.hospitalId = :hospitalId and s.staffId in :staffIds and s.day in :days")
    List<Shift> cells(String hospitalId, Collection<String> staffIds, Collection<LocalDate> days);

    List<Shift> findByStaffIdAndDayGreaterThanEqual(String staffId, LocalDate from);
}
