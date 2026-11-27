package com.datingapp.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import com.datingapp.user.UserService;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Duration;
import java.util.List;

/**
 * Stateless API security with two token types:
 * <ul>
 *   <li>{@code /api/v1/admin/**}: admin tokens (admin audience, {@code role} claim → {@code ROLE_*});</li>
 *   <li>everything else: user tokens (user audience).</li>
 * </ul>
 * Each chain has its own decoder, so a user token is rejected on admin APIs and vice versa.
 * Public endpoints are listed explicitly; everything else requires a valid token.
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(CorsProperties.class)
public class SecurityConfig {

    private static final String[] PUBLIC_ENDPOINTS = {
            "/api/v1/system/status",
            "/api/v1/auth/**",
            // WebSocket handshake; the STOMP CONNECT frame carries and checks the access token.
            "/ws",
            // Payment-provider webhooks authenticate with their own signature.
            "/api/v1/webhooks/**",
            "/actuator/health",
            "/actuator/health/**",
            "/v3/api-docs",
            "/v3/api-docs/**",
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/error"
    };

    @Bean
    @Order(1)
    SecurityFilterChain adminSecurityFilterChain(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                                 @Qualifier("adminJwtDecoder") JwtDecoder adminDecoder)
            throws Exception {
        JwtAuthenticationConverter roles = new JwtAuthenticationConverter();
        roles.setJwtGrantedAuthoritiesConverter(jwt -> {
            String role = jwt.getClaimAsString("role");
            return role == null ? List.of() : List.of(new SimpleGrantedAuthority("ROLE_" + role));
        });
        common(http.securityMatcher("/api/v1/admin/**"), errorHandler)
                .oauth2ResourceServer(rs -> rs
                        .jwt(jwt -> jwt.decoder(adminDecoder).jwtAuthenticationConverter(roles))
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/auth/login").permitAll()
                        .anyRequest().hasAnyRole("SUPER_ADMIN", "MODERATOR", "SUPPORT"));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain userSecurityFilterChain(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
                                                JwtDecoder userDecoder, UserService users,
                                                com.datingapp.profile.ActivityTracker activity) throws Exception {
        common(http, errorHandler)
                .addFilterAfter(new ActiveAccountFilter(users, activity, errorHandler), BearerTokenAuthenticationFilter.class)
                // Invalid or expired tokens get the same 401 envelope as missing ones.
                .oauth2ResourceServer(rs -> rs
                        .jwt(jwt -> jwt.decoder(userDecoder))
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .anyRequest().authenticated());
        return http.build();
    }

    private static HttpSecurity common(HttpSecurity http, JsonSecurityErrorHandler errorHandler) throws Exception {
        return http
                // Token-based API with no cookies/sessions, so CSRF protection is not applicable.
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {
                })
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h.referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
                .exceptionHandling(eh -> eh.authenticationEntryPoint(errorHandler).accessDeniedHandler(errorHandler));
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(properties.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-Id"));
        config.setExposedHeaders(List.of("X-Request-Id"));
        config.setAllowCredentials(false);
        config.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
