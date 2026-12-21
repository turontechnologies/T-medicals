package com.turontechnologies.tmedicals.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Type-safe binding for the {@code app.*} block in application.yml.
 * Add new application settings here rather than sprinkling {@code @Value} around.
 *
 * @param frontendUrl where emailed links point, without a trailing slash
 * @param timezone    decides what "today" means for calendar dates
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @Valid Api api,
        Cors cors,
        @Valid @NotNull Security security,
        @NotBlank String frontendUrl,
        @NotNull ZoneId timezone,
        @Valid @NotNull Mail mail,
        @Valid @NotNull Bootstrap bootstrap,
        @Valid @NotNull Paystack paystack) {

    public record Api(@NotBlank String basePath) {}

    public record Cors(List<String> allowedOrigins) {}

    public record Security(@Valid @NotNull Jwt jwt, @NotNull Duration inviteTtl, @NotNull Duration passwordResetTtl) {}

    public record Jwt(
            @NotBlank @Size(min = 32, message = "JWT secret must be at least 32 characters") String secret,
            @NotNull Duration accessTokenTtl,
            @NotNull Duration refreshTokenTtl) {}

    public record Mail(@NotBlank String from) {}

    /**
     * Paystack, for online payments. With no secret key, online payments answer 503 and the rest
     * of billing works as normal.
     *
     * @param fallbackEmail sent to Paystack for patients with no email on file
     */
    public record Paystack(
            String secretKey, String publicKey, @NotBlank String baseUrl, @NotBlank String currency,
            @NotBlank String fallbackEmail) {

        public boolean configured() {
            return secretKey != null && !secretKey.isBlank() && publicKey != null && !publicKey.isBlank();
        }
    }

    /** The first platform admin, invited at startup when there are none. Blank email = do nothing. */
    public record Bootstrap(String adminName, String adminEmail) {}
}
