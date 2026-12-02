package com.delivery.backend.config;

import com.delivery.backend.security.JwtAuthenticationFilter;
import com.delivery.backend.security.RateLimitFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RateLimitFilter rateLimitFilter;
    private final List<String> allowedOrigins;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            RateLimitFilter rateLimitFilter,
            @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:5174}") String allowedOriginsCsv) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.allowedOrigins = Arrays.stream(allowedOriginsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))

            .csrf(csrf -> csrf.disable())

            .formLogin(form -> form.disable())
            .httpBasic(basic -> basic.disable())

            .headers(headers -> headers
                .frameOptions(frame -> frame.deny())
                .referrerPolicy(referrer -> referrer
                    .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .permissionsPolicyHeader(permissions -> permissions
                    .policy("geolocation=(self), camera=(), microphone=()"))
                .httpStrictTransportSecurity(hsts -> hsts
                    .includeSubDomains(true)
                    .maxAgeInSeconds(31536000))
                .contentSecurityPolicy(csp -> csp
                    .policyDirectives("default-src 'none'; frame-ancestors 'none'"))
            )

            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )

            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/repartidor/login").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/pwa/auth/login").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/empresas").permitAll()

                // Endpoints exclusivos de PWA Repartidor
                .requestMatchers("/api/v1/pwa/**").hasRole("REPARTIDOR")

                // Rutas exclusivas de ADMIN
                .requestMatchers(HttpMethod.PATCH, "/api/v1/empresas/*/estado").hasRole("ADMIN")
                .requestMatchers("/api/v1/alertas/**", "/api/v1/auditoria/**").hasRole("ADMIN")

                // Empresas: solo ADMIN y EMPRESA
                .requestMatchers("/api/v1/empresas/**").hasAnyRole("ADMIN", "EMPRESA")

                // Reclamos e incidencias: ADMIN y EMPRESA (evaluado antes de /pedidos/**)
                .requestMatchers("/api/v1/reclamos/**", "/api/v1/pedidos/*/reclamos").hasAnyRole("ADMIN", "EMPRESA")

                // Pedidos y Seguimiento de ubicaciones (EMPRESA y REPARTIDOR)
                .requestMatchers(HttpMethod.POST, "/api/v1/pedidos").hasRole("EMPRESA")
                .requestMatchers(HttpMethod.PUT, "/api/v1/pedidos/*").hasRole("EMPRESA")
                .requestMatchers("/api/v1/pedidos/**").hasAnyRole("EMPRESA", "REPARTIDOR")
                .requestMatchers("/api/v1/ubicaciones/**").hasAnyRole("EMPRESA", "REPARTIDOR")
                .requestMatchers("/api/v1/repartidores/*/pedidos/*/ubicaciones").hasAnyRole("EMPRESA", "REPARTIDOR")

                // Repartidores: ADMIN administra el padrón; REPARTIDOR puede actualizar su disponibilidad de turno
                .requestMatchers(HttpMethod.POST, "/api/v1/repartidores").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/v1/repartidores/*").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PATCH, "/api/v1/repartidores/*/estado").hasAnyRole("ADMIN", "REPARTIDOR")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/repartidores/*").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/v1/repartidores", "/api/v1/repartidores/*").hasAnyRole("ADMIN", "EMPRESA", "REPARTIDOR")

                .anyRequest().authenticated()
            )

            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json");
                    response.setCharacterEncoding("UTF-8");
                    response.getWriter().write(
                        "{\"status\":401,\"error\":\"No autorizado\"," +
                        "\"message\":\"Debes autenticarte para acceder a este recurso\"}"
                    );
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json");
                    response.setCharacterEncoding("UTF-8");
                    response.getWriter().write(
                        "{\"status\":403,\"error\":\"Acceso denegado\"," +
                        "\"message\":\"No tienes permisos para realizar esta operación\"}"
                    );
                })
            )

            .addFilterBefore(
                jwtAuthenticationFilter,
                UsernamePasswordAuthenticationFilter.class
            )
            .addFilterBefore(
                rateLimitFilter,
                JwtAuthenticationFilter.class
            );

        return http.build();
    }

    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter>
            jwtFilterRegistration(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration =
                new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<RateLimitFilter>
            rateLimitFilterRegistration(RateLimitFilter filter) {
        FilterRegistrationBean<RateLimitFilter> registration =
                new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(allowedOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        configuration.setExposedHeaders(List.of("Authorization"));
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
