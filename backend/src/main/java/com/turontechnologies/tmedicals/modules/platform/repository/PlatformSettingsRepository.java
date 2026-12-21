package com.turontechnologies.tmedicals.modules.platform.repository;

import com.turontechnologies.tmedicals.modules.platform.entity.PlatformSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformSettingsRepository extends JpaRepository<PlatformSettings, Integer> {}
