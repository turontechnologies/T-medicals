package com.turontechnologies.tmedicals.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Type-safe binding for the {@code app.*} block in application.yml.
 * Add new application settings here rather than sprinkling {@code @Value} around.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(Api api, Cors cors, Security security) {

    public record Api(@NotBlank String basePath) {}

    public record Cors(List<String> allowedOrigins) {}

    public record Security(Jwt jwt) {}

    public record Jwt(
            @NotBlank @Size(min = 32, message = "JWT secret must be at least 32 characters") String secret,
            Duration accessTokenTtl,
            Duration refreshTokenTtl) {}
}
