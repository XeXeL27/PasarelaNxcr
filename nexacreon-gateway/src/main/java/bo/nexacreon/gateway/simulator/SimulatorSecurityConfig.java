package bo.nexacreon.gateway.simulator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

/**
 * Cadena de seguridad propia de lo que el simulador expone sin sesion de la pasarela:
 *   /sim/bank/**                 el banco simulado
 *   POST /sim/merchant-hooks/*   el receptor de avisos de las tiendas de prueba
 * Va antes que la cadena principal y NO usa oauth2ResourceServer ni el filtro de API key: el filtro
 * de tokens Bearer de la pasarela rechazaria con 401 los tokens del banco simulado ("SIM.<uuid>"),
 * que no son JWT. El propio SimulatedBankController valida su token.
 *
 * Como no piden sesion, solo se aceptan peticiones de la misma maquina y con la clave interna del
 * arranque (el banco) o JSON (el receptor); ver SimulatorRequestMatchers. Cualquier otra recibe 403.
 */
@Configuration
@ConditionalOnSimulator
public class SimulatorSecurityConfig {

    @Bean
    @Order(1)
    SecurityFilterChain simulatedBankChain(HttpSecurity http,
                                           @Value("${" + SimulatorEnvironmentPostProcessor.INTERNAL_KEY + "}") String internalKey)
            throws Exception {
        AntPathRequestMatcher bankPath = new AntPathRequestMatcher("/sim/bank/**");
        AntPathRequestMatcher hooksPath = new AntPathRequestMatcher("/sim/merchant-hooks/*", HttpMethod.POST.name());
        http
                .securityMatcher(new OrRequestMatcher(bankPath, hooksPath))
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(new AndRequestMatcher(bankPath, SimulatorRequestMatchers.bank(internalKey))).permitAll()
                        .requestMatchers(new AndRequestMatcher(hooksPath, SimulatorRequestMatchers.merchantHooks())).permitAll()
                        .anyRequest().denyAll());
        return http.build();
    }
}
