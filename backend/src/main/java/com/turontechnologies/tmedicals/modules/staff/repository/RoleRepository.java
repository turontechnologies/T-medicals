package com.turontechnologies.tmedicals.modules.staff.repository;

import com.turontechnologies.tmedicals.modules.staff.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, String> {

    java.util.Optional<Role> findByIdAndHospitalId(String id, String hospitalId);

    java.util.List<Role> findByHospitalId(String hospitalId);
}
