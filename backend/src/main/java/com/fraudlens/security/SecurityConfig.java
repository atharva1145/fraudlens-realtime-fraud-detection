package com.fraudlens.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .headers(h -> h.frameOptions(f -> f.sameOrigin()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Auth, OpenAPI, Health & SSE stream
                        .requestMatchers("/api/v1/auth/**", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/info", "/h2-console/**").permitAll()
                        .requestMatchers("/api/v1/alerts/stream").permitAll()
                        // Public read-only dashboard & telemetry feeds (including VIEWER role)
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/dashboard/**",
                                "/api/v1/transactions/**",
                                "/api/v1/alerts/**",
                                "/api/v1/cases/**",
                                "/api/v1/accounts/**",
                                "/api/v1/users/**",
                                "/api/v1/rules/**",
                                "/api/v1/audit-logs/**")
                        .permitAll()
                        // Transaction ingestion, sandbox gateway & simulation lab
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/transactions/**",
                                "/api/v1/sandbox-gateway/**",
                                "/api/v1/simulator/**",
                                "/api/v1/datasets/**")
                        .permitAll()
                        // Governance: Rule management requires ADMIN
                        .requestMatchers("/api/v1/rules/**").hasRole("ADMIN")
                        // Investigation actions: Case resolution, alert triage & account status require ANALYST or ADMIN
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/cases/**", "/api/v1/alerts/**", "/api/v1/accounts/**")
                        .hasAnyRole("ANALYST", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/accounts/**", "/api/v1/users/**")
                        .hasAnyRole("ANALYST", "ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
