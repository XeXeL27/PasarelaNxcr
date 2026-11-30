package bo.nexacreon.gateway.simulator;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Con el simulador activo (nexacreon.bank.environment=SIMULATOR) deja listas dos cosas antes de que
 * se creen los beans, y solo con propiedades (asi el conector del banco y el simulador no se importan):
 *
 *   - nexacreon.simulator.internal-key: clave aleatoria (32 bytes) que se genera en cada arranque y
 *     solo vive en memoria. El conector la manda en la cabecera X-Nexacreon-Sim-Key y el banco
 *     simulado (/sim/bank/**) la exige: asi ningun proceso o pagina web de la maquina, ni nadie
 *     detras de un proxy, puede hablarle al banco simulado.
 *   - nexacreon.bank.account-id / authorization-id: si estan vacias se usan las credenciales publicas
 *     del simulador (nexacreon.simulator.*). Con el banco real nunca se completan solas.
 *
 * Se registra en META-INF/spring.factories.
 */
public class SimulatorEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String INTERNAL_KEY = "nexacreon.simulator.internal-key";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        if (!SimulatorMode.isActive(env)) {
            return;
        }
        Map<String, Object> defaults = new LinkedHashMap<>();
        if (isBlank(env.getProperty(INTERNAL_KEY))) {
            byte[] raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            defaults.put(INTERNAL_KEY, HexFormat.of().formatHex(raw));
        }
        if (isBlank(env.getProperty("nexacreon.bank.account-id"))) {
            defaults.put("nexacreon.bank.account-id", env.getProperty("nexacreon.simulator.account-id", "nexacreon-sim-account"));
        }
        if (isBlank(env.getProperty("nexacreon.bank.authorization-id"))) {
            defaults.put("nexacreon.bank.authorization-id",
                    env.getProperty("nexacreon.simulator.authorization-id", "nexacreon-sim-secret"));
        }
        if (!defaults.isEmpty()) {
            env.getPropertySources().addFirst(new MapPropertySource("simulatorDefaults", defaults));
        }
    }

    @Override
    public int getOrder() {
        // Despues de leer los archivos de configuracion (application.properties y demas).
        return Ordered.LOWEST_PRECEDENCE;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
