package com.bookingplatform.pricing.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * - POST /api/v1/pricing/quotes : người dùng đã đăng nhập (mọi vai trò) xin báo
 * giá
 * - GET /api/v1/pricing/quotes/{id}: chỉ SERVICE hoặc ADMIN (booking-service
 * kiểm tra báo giá trước khi đặt phòng)
 * - /api/v1/host/** : chỉ HOST; quyền sở hữu loại phòng được kiểm tra thêm
 * trong use case
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus", "/error")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/pricing/quotes/**").hasAnyRole("SERVICE", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/pricing/quotes").authenticated()
                        .requestMatchers("/api/v1/host/**").hasRole("HOST")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(rolesConverter())));
        return http.build();
    }

    /**
     * Biến claim "roles": ["HOST"] trong JWT thành quyền ROLE_HOST để hasRole hiểu
     * được.
     */
    private static JwtAuthenticationConverter rolesConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
