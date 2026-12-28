package com.turontechnologies.tmedicals.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Runs the background jobs: email retries every minute, cleanup every night. Tests switch it off with
 * {@code app.jobs.enabled=false} and call the jobs directly.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.jobs.enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {}
