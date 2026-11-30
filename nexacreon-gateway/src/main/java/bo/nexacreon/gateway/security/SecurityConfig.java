package bo.nexacreon.gateway.security;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

import bo.nexacreon.gateway.merchant.MerchantRepository;

/**
 * Cadena principal (@Order(2); la del banco simulado va antes, con @Order(1)). Rutas:
 *   /webhooks/**      publico (el webhook valida su propio secreto)
 *   /api/auth/login   publico
 *   /api/v1/**        tiendas, con X-Api-Key
 *   /api/panel/**     panel, cualquier usuario con sesion (cada comercio ve solo lo suyo)
 *   /api/admin/**     panel, solo ADMIN
 *   /sim/bank/**      banco simulado (solo en SIMULATOR): cadena propia, ver SimulatorSecurityConfig
 *   POST /sim/merchant-hooks/*  receptor de avisos de prueba (solo en SIMULATOR): misma cadena propia
 *   /sim/qr/{id}/pay  simulador (solo en SIMULATOR): pagar un QR, ADMIN o MERCHANT
 *   /sim/**           demas controles del simulador, solo ADMIN
 *   resto             el panel (archivos estaticos), publico
 *
 * Cabeceras: CSP estricta (solo scripts propios), sin iframes de otros sitios, HSTS (cuando llega
 * por HTTPS), sin Referer hacia otros sitios y sin camara/microfono/ubicacion.
 */
@Configuration
public class SecurityConfig {

    /** Politica de contenido del panel: todo sale de este mismo servidor. */
    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline'",
            "img-src 'self' data: blob:",
            "font-src 'self' data:",
            "connect-src 'self'",
            "worker-src 'self' blob:",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    @Bean
    @Order(2)
    SecurityFilterChain securityFilterChain(HttpSecurity http, MerchantRepository merchants, UserService users,
                                            JsonSecurityHandlers handlers, JwtDecoder jwtDecoder) throws Exception {
        JwtAuthenticationConverter jwtConverter = new JwtAuthenticationConverter();
        jwtConverter.setJwtGrantedAuthoritiesConverter(jwt ->
                List.of(new SimpleGrantedAuthority("ROLE_" + jwt.getClaimAsString(JwtService.CLAIM_ROLE))));

        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h
                        .contentSecurityPolicy(c -> c.policyDirectives(CONTENT_SECURITY_POLICY))
                        .frameOptions(f -> f.deny())
                        .httpStrictTransportSecurity(t -> t.includeSubDomains(true).maxAgeInSeconds(31_536_000))
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy",
                                "camera=(), microphone=(), geolocation=(), payment=()")))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/webhooks/**", "/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers("/api/v1/**").hasRole("API")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/panel/**", "/api/auth/**").hasAnyRole("ADMIN", "MERCHANT")
                        .requestMatchers("/api/**").denyAll()
                        .requestMatchers(HttpMethod.POST, "/sim/qr/*/pay").hasAnyRole("ADMIN", "MERCHANT")
                        .requestMatchers("/sim/**").hasRole("ADMIN")
                        .anyRequest().permitAll())
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.decoder(jwtDecoder).jwtAuthenticationConverter(jwtConverter))
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers))
                .exceptionHandling(e -> e.authenticationEntryPoint(handlers).accessDeniedHandler(handlers))
                .addFilterBefore(new ApiKeyAuthenticationFilter(merchants, handlers), BearerTokenAuthenticationFilter.class)
                .addFilterAfter(new SessionValidationFilter(users, handlers), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(JwtService jwt) {
        return jwt.decoder();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
