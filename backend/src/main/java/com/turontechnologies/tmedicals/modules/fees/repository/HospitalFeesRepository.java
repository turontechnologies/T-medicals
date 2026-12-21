package com.turontechnologies.tmedicals.modules.fees.repository;

import com.turontechnologies.tmedicals.modules.fees.entity.HospitalFees;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HospitalFeesRepository extends JpaRepository<HospitalFees, String> {}
