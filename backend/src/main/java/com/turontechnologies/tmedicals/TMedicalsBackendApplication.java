package com.turontechnologies.tmedicals;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/** Sign-in is our own (JWT), so Spring's generated in-memory user is switched off. */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class TMedicalsBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(TMedicalsBackendApplication.class, args);
    }
}
