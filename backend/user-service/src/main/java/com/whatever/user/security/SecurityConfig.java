package com.whatever.user.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.whatever.user.web.I18n;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Toate rutele sunt protejate implicit; doar cele listate aici sunt publice.
 * Rutele /api/admin/** cer rolul ADMIN.
 */
@Configuration
public class SecurityConfig {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService, BanList bans) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/health", "/api/health/db", "/error").permitAll()
                        // Pozele de profil se încarcă direct în <img>/<Image>, fără token (au versiunea în link).
                        .requestMatchers(HttpMethod.GET, "/api/avatars/**").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/users/login",
                                "/api/users/register",
                                "/api/users/refresh",
                                "/api/users/logout",
                                "/api/users/password-reset/request",
                                "/api/users/password-reset/confirm").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, ex) ->
                                writeError(request, response, 401, "Autentificare necesară."))
                        .accessDeniedHandler((request, response, ex) ->
                                writeError(request, response, 403, "Acces interzis.")))
                .addFilterBefore(new JwtAuthFilter(jwtService, bans), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors-origin}") String origins,
                                                    @Value("${app.cors-origin-patterns}") String patterns) {
        List<String> allowed = new ArrayList<>(split(origins));
        allowed.addAll(split(patterns));
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(allowed);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    static List<String> split(String value) {
        if (value == null) return List.of();
        return Arrays.stream(value.split(",")).map(String::trim).filter(item -> !item.isEmpty()).toList();
    }

    static void writeError(HttpServletRequest request, HttpServletResponse response, int status, String message)
            throws IOException {
        String text = I18n.translate(message, I18n.language(request.getHeader("Accept-Language")));
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"error\":\"" + text.replace("\"", "'") + "\"}");
    }

    /** 403 pentru un cont cu ban; aplicația arată pagina de ban din câmpul "ban". */
    static void writeBanned(HttpServletRequest request, HttpServletResponse response, BanList.Ban ban) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", I18n.translate("Contul tău are ban.", I18n.language(request.getHeader("Accept-Language"))));
        body.put("ban", ban.view());
        response.setStatus(403);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(JSON.writeValueAsString(body));
    }
}
