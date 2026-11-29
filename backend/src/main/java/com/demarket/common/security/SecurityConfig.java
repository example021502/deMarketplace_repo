package com.demarket.common.security;

import com.demarket.common.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.session.DisableEncodeUrlFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String API = "/api/v1";

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http,
                                    JwtService jwtService,
                                    RateLimitFilter rateLimitFilter,
                                    AppProperties props,
                                    ObjectMapper mapper) throws Exception {
        var jwtFilter = new JwtAuthenticationFilter(jwtService);
        var httpsFilter = new HttpsEnforcementFilter(props);

        http
                .csrf(AbstractHttpConfigurer::disable)              // stateless bearer-token API, no cookies
                .cors(c -> c.configurationSource(corsSource(props)))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31_536_000))
                        .frameOptions(f -> f.deny())
                        .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> writeError(mapper, res, 401, "UNAUTHORIZED", "Authentication is required."))
                        .accessDeniedHandler((req, res, ex) -> writeError(mapper, res, 403, "FORBIDDEN", "You do not have permission to do this.")))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // ---- authentication endpoints
                        .requestMatchers(API + "/auth/change-password").authenticated()
                        .requestMatchers(API + "/auth/**").permitAll()
                        // ---- provider / courier callbacks (authenticated by signature, not by JWT)
                        .requestMatchers(API + "/payments/webhooks/**", API + "/delivery/webhooks/**").permitAll()
                        .requestMatchers("/ws/**", "/media/**", "/error").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        // ---- account-specific paths first, so "/users/me" is never treated as the public "/users/{id}"
                        .requestMatchers(API + "/users/me", API + "/users/me/**").authenticated()
                        .requestMatchers(API + "/businesses/me").authenticated()
                        // ---- guest browsing (read only)
                        .requestMatchers(HttpMethod.GET,
                                API + "/listings", API + "/listings/*",
                                API + "/search/**",
                                API + "/categories", API + "/categories/**",
                                API + "/locations/**",
                                API + "/users/*", API + "/users/*/reviews",
                                API + "/businesses/*",
                                API + "/subscriptions/plans", API + "/promotions/packages",
                                API + "/payments/providers",
                                API + "/ads").permitAll()
                        .requestMatchers(HttpMethod.POST, API + "/ads/*/click").permitAll()
                        // ---- staff
                        .requestMatchers(API + "/admin/**").hasAnyRole("ADMIN", "MODERATOR")
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(httpsFilter, DisableEncodeUrlFilter.class)
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** RateLimitFilter is a bean (it has a scheduled cleanup) - make sure it only runs inside the security chain. */
    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitRegistration(RateLimitFilter filter) {
        FilterRegistrationBean<RateLimitFilter> reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    private static CorsConfigurationSource corsSource(AppProperties props) {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOrigins(props.getCors().getAllowedOrigins());
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "Idempotency-Key"));
        cfg.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource src = new UrlBasedCorsConfigurationSource();
        src.registerCorsConfiguration("/**", cfg);
        return src;
    }

    private static void writeError(ObjectMapper mapper, HttpServletResponse res, int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(res.getOutputStream(), Map.of("timestamp", Instant.now().toString(), "status", status, "code", code, "message", message));
    }
}
