package com.turontechnologies.tmedicals.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /** Inject this instead of calling {@code Instant.now()}, so tests can control time. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
