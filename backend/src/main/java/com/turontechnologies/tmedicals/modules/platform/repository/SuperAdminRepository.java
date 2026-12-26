package com.turontechnologies.tmedicals.modules.platform.repository;

import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SuperAdminRepository extends JpaRepository<SuperAdmin, String> {

    Optional<SuperAdmin> findByEmail(String email);

    @org.springframework.data.jpa.repository.Query("select a.id from SuperAdmin a")
    java.util.List<String> allIds();
}
