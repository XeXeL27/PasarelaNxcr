package bo.nexacreon.gateway.simulator;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.security.web.util.matcher.RequestMatcher;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Quien puede llamar a lo que el simulador expone sin sesion de la pasarela. Todas las reglas
 * piden, ademas de que la peticion venga de la misma maquina:
 *   - origen de loopback (127.0.0.1, ::1);
 *   - nada de cabeceras de proxy (X-Forwarded-For, Forwarded, X-Real-IP, X-Forwarded-Host,
 *     X-Forwarded-Proto, Via): delatan que paso por un proxy inverso, y detras de uno el origen que
 *     se ve es el del proxy;
 *   - Host de la propia maquina (localhost, 127.0.0.1, [::1]): contra el DNS rebinding.
 * El banco simulado ademas exige la clave interna del arranque (ver SimulatorEnvironmentPostProcessor).
 * El receptor de avisos, que llama el WebhookDispatcher sin conocer esa clave, exige Content-Type
 * application/json: un navegador no puede mandarlo en una peticion "simple" entre sitios.
 */
public final class SimulatorRequestMatchers {

    /** Cabecera con la clave interna; el conector del banco usa el mismo nombre. */
    public static final String KEY_HEADER = "X-Nexacreon-Sim-Key";

    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1");
    private static final Set<String> HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");
    private static final List<String> PROXY_HEADERS = List.of("X-Forwarded-For", "Forwarded", "X-Real-IP",
            "X-Forwarded-Host", "X-Forwarded-Proto", "Via");

    private SimulatorRequestMatchers() {
    }

    /** Banco simulado: misma maquina y clave interna. */
    public static RequestMatcher bank(String internalKey) {
        return request -> sameMachine(request) && validKey(request, internalKey);
    }

    /** Receptor de avisos de las tiendas de prueba: misma maquina y JSON. */
    public static RequestMatcher merchantHooks() {
        return request -> sameMachine(request) && isJson(request);
    }

    static boolean sameMachine(HttpServletRequest request) {
        if (!LOOPBACK.contains(request.getRemoteAddr())) {
            return false;
        }
        for (String header : PROXY_HEADERS) {
            if (request.getHeader(header) != null) {
                return false;
            }
        }
        String host = request.getServerName();
        return host != null && HOSTS.contains(host.toLowerCase(Locale.ROOT));
    }

    private static boolean validKey(HttpServletRequest request, String internalKey) {
        String sent = request.getHeader(KEY_HEADER);
        return internalKey != null && !internalKey.isBlank() && sent != null
                && MessageDigest.isEqual(internalKey.getBytes(StandardCharsets.UTF_8), sent.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isJson(HttpServletRequest request) {
        String type = request.getContentType();
        return type != null && type.toLowerCase(Locale.ROOT).startsWith("application/json");
    }
}
