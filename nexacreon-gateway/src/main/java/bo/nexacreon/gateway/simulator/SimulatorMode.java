package bo.nexacreon.gateway.simulator;

import java.util.Locale;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * Unica forma de saber si el simulador esta activo (nexacreon.bank.environment=SIMULATOR). La usan
 * la condicion de los componentes y el post procesador del entorno, asi que no pueden discrepar.
 *
 * Lee el valor con el mismo Binder que usa Spring Boot para las propiedades de configuracion y lo
 * normaliza igual que su conversor de enums: sin espacios, sin mayusculas y sin signos (" simulator ",
 * "Simulator" y "SIMULATOR" son lo mismo). No importa el enum del conector: este paquete no depende
 * del resto de la pasarela.
 */
final class SimulatorMode {

    static final String PROPERTY = "nexacreon.bank.environment";

    private SimulatorMode() {
    }

    static boolean isActive(Environment env) {
        return Binder.get(env).bind(PROPERTY, String.class)
                .map(SimulatorMode::normalize)
                .map("simulator"::equals)
                .orElse(false);
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
