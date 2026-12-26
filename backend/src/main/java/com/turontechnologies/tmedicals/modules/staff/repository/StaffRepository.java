package com.turontechnologies.tmedicals.modules.staff.repository;

import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface StaffRepository extends JpaRepository<Staff, String>, JpaSpecificationExecutor<Staff> {

    Optional<Staff> findByIdAndHospitalId(String id, String hospitalId);

    boolean existsByRoleId(String roleId);

    List<Staff> findByRoleId(String roleId);

    @Query("select s.role.id as roleId, count(s) as total from Staff s where s.hospitalId = :hospitalId group by s.role.id")
    List<RoleCount> countByRole(String hospitalId);

    interface RoleCount {
        String getRoleId();

        long getTotal();
    }

    Optional<Staff> findByEmail(String email);

    /** Active staff per hospital. Suspended staff are left out, as on the hospital page. */
    @Query("""
            select s.hospitalId as hospitalId, count(s) as total from Staff s
            where s.hospitalId in :ids and s.status = :status group by s.hospitalId
            """)
    List<HospitalCount> countByHospital(Collection<String> ids, StaffStatus status);

    List<Staff> findByHospitalIdAndStatus(String hospitalId, StaffStatus status);

    List<Staff> findByHospitalIdAndEmailIn(String hospitalId, Collection<String> emails);

    interface HospitalCount {
        String getHospitalId();

        long getTotal();
    }
}
