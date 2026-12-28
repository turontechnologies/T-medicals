package com.turontechnologies.tmedicals.config;

import com.turontechnologies.tmedicals.security.PrincipalLoader;
import com.turontechnologies.tmedicals.security.SecurityErrorWriter;
import com.turontechnologies.tmedicals.security.UserKind;
import com.turontechnologies.tmedicals.security.jwt.JwtAuthenticationFilter;
import com.turontechnologies.tmedicals.security.jwt.JwtService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless JWT security. Everything needs a signed-in user except health checks, API docs and the
 * endpoints people use while signed out. Module and level checks are made in the services.
 */
@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] PUBLIC_ENDPOINTS = {
        "/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html"
    };

    /** Relative to {@code app.api.base-path}. */
    private static final List<String> PUBLIC_AUTH = List.of(
            "/auth/login", "/auth/refresh", "/auth/accept-invite", "/auth/forgot-password", "/auth/reset-password");

    private final AppProperties appProperties;
    private final JwtService jwtService;
    private final PrincipalLoader principalLoader;
    private final SecurityErrorWriter errorWriter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        String base = appProperties.api().basePath();
        String[] publicAuth = PUBLIC_AUTH.stream().map(path -> base + path).toArray(String[]::new);
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.POST, publicAuth).permitAll()
                        .requestMatchers(HttpMethod.POST, base + "/payments/paystack/webhook").permitAll()
                        // Result files open in <img> and new tabs, so they carry a signed, short-lived link instead of a token.
                        .requestMatchers(HttpMethod.GET, base + "/lab/files/*").permitAll()
                        .requestMatchers(base + "/platform/**").hasRole(UserKind.SUPER.name())
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(errorWriter).accessDeniedHandler(errorWriter))
                .addFilterBefore(
                        new JwtAuthenticationFilter(jwtService, principalLoader),
                        UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(appProperties.cors().allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        // Lets the page read the server's file name on CSV downloads and receipts.
        config.setExposedHeaders(List.of("Content-Disposition"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
