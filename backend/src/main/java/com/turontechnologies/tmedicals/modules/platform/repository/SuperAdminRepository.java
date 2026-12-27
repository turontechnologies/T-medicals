package com.turontechnologies.tmedicals.modules.platform.repository;

import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SuperAdminRepository extends JpaRepository<SuperAdmin, String>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<SuperAdmin> {

    boolean existsByRoleId(String roleId);

    /** Super Admins who can sign in and hold the locked full-access role, other than {@code except}. */
    @org.springframework.data.jpa.repository.Query("""
            select count(a) from SuperAdmin a
            where a.role.locked = true and a.status = com.turontechnologies.tmedicals.modules.auth.account.AccountStatus.ACTIVE
              and a.id <> :except
            """)
    long countOtherActiveFullAccess(String except);

    @org.springframework.data.jpa.repository.Query("select a.role.id as roleId, count(a) as total from SuperAdmin a group by a.role.id")
    java.util.List<RoleCount> countByRole();

    interface RoleCount {
        String getRoleId();

        long getTotal();
    }


    Optional<SuperAdmin> findByEmail(String email);

    @org.springframework.data.jpa.repository.Query("select a.id from SuperAdmin a")
    java.util.List<String> allIds();
}
