package bo.nexacreon.gateway.provider.bank;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;

@Configuration
public class BankConfig {

    private static final Logger log = LoggerFactory.getLogger(BankConfig.class);

    /** Mismo nombre que usa el simulador integrado para la clave interna. */
    static final String SIMULATOR_KEY_HEADER = "X-Nexacreon-Sim-Key";

    private static boolean isIntegratedSimulator(BankProperties props) {
        return props.environment() == BankEnvironment.SIMULATOR && props.resolvedBaseUrl().isEmpty();
    }

    /**
     * Con el simulador integrado y sin URL configurada, el conector le habla por HTTP a esta misma
     * pasarela (mismo puerto), en /sim/bank. Con el banco real usa la URL configurada (BANK_BASE_URL).
     */
    @Bean
    RestClient bankRestClient(RestClient.Builder builder, BankProperties props,
                              @Value("${server.port:8080}") int port,
                              @Value("${server.servlet.context-path:}") String contextPath,
                              @Value("${nexacreon.simulator.internal-key:}") String simulatorKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.connectTimeout());
        factory.setReadTimeout(props.readTimeout());

        String baseUrl = baseUrlFor(props, port, contextPath);
        log.info("Conector del banco: ambiente={} url={}", props.environment(), baseUrl);
        if (props.environment() == BankEnvironment.SIMULATOR && !props.resolvedBaseUrl().isEmpty()) {
            log.warn("Hay una URL del banco configurada con el simulador activo: se usara {} en lugar del simulador integrado",
                    baseUrl);
        }
        if (props.environment() == BankEnvironment.PROD) {
            log.warn("Conector del banco en PRODUCCION: los QR generados cobran dinero real");
        }

        builder.baseUrl(baseUrl).requestFactory(factory);
        if (isIntegratedSimulator(props) && !simulatorKey.isBlank()) {
            // El banco simulado solo atiende a quien conoce la clave de este arranque (se publica como
            // propiedad para que este paquete no dependa del del simulador).
            builder.defaultHeader(SIMULATOR_KEY_HEADER, simulatorKey);
        }
        return builder.build();
    }

    /** Con el simulador y sin URL configurada: esta misma pasarela. En los demas casos, la URL configurada. */
    static String baseUrlFor(BankProperties props, int port, String contextPath) {
        String configured = props.resolvedBaseUrl();
        if (props.environment() != BankEnvironment.SIMULATOR || !configured.isEmpty()) {
            return configured;
        }
        if (port == 0) {
            throw new IllegalStateException("Con el simulador integrado server.port no puede ser 0");
        }
        String ctx = contextPath == null ? "" : contextPath.trim();
        if (ctx.endsWith("/")) {
            ctx = ctx.substring(0, ctx.length() - 1);
        }
        return "http://localhost:" + port + ctx + "/sim/bank";
    }

    @Bean
    BankQrProvider bankQrProvider(RestClient bankRestClient, BankProperties props, ObjectMapper mapper, Clock clock) {
        return new BankQrProvider(bankRestClient, props, mapper, clock);
    }
}
