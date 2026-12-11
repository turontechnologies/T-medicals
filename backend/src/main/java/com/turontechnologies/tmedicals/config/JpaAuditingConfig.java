package com.turontechnologies.tmedicals.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** Populates {@code createdAt}/{@code updatedAt} on {@link com.turontechnologies.tmedicals.common.entity.BaseEntity}. */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {}
