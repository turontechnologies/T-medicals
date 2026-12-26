package com.turontechnologies.tmedicals.modules.laboratory.repository;

import com.turontechnologies.tmedicals.modules.laboratory.entity.LabFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LabFileRepository extends JpaRepository<LabFile, String> {}
