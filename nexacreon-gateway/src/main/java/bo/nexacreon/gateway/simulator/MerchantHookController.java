package bo.nexacreon.gateway.simulator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Hace de "sistema del comercio" para probar los avisos automaticos de la pasarela: recibe los
 * avisos de las tiendas de prueba (ej. TIENDA 2 apunta a /sim/merchant-hooks/tienda-2) y guarda
 * los ultimos 50 en memoria para verlos en el panel (Simulador de cobros). No existe en el banco real.
 *
 * Recibir avisos (POST) no pide sesion, porque lo llama la propia pasarela; por eso se limita lo
 * que guarda: 50 avisos y 64 KB de cuerpo por aviso. Ver la lista (GET) es solo del administrador.
 */
@RestController
@RequestMapping("/sim/merchant-hooks")
@ConditionalOnSimulator
public class MerchantHookController {

    private static final Logger log = LoggerFactory.getLogger(MerchantHookController.class);
    private static final int KEEP = 50;
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final int MAX_FIELD_CHARS = 200;

    private final Clock clock;
    private final Deque<Map<String, Object>> received = new ArrayDeque<>();

    public MerchantHookController(Clock clock) {
        this.clock = clock;
    }

    @PostMapping("/{tag}")
    public ResponseEntity<Map<String, Object>> receive(@PathVariable String tag, @RequestHeader HttpHeaders headers,
                                                       HttpServletRequest request) throws IOException {
        // Se leen a lo sumo MAX + 1 bytes: si hay mas, se responde 413 sin leer el resto del cuerpo.
        byte[] raw = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (raw.length > MAX_BODY_BYTES) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .body(Map.of("ok", false, "message", "El aviso supera los 64 KB"));
        }
        String body = new String(raw, StandardCharsets.UTF_8);
        String store = limit(tag, MAX_FIELD_CHARS);
        Map<String, Object> hook = new LinkedHashMap<>();
        hook.put("receivedAt", Instant.now(clock).toString());
        hook.put("store", store);
        hook.put("event", limit(headers.getFirst("X-Nexacreon-Event"), MAX_FIELD_CHARS));
        hook.put("delivery", limit(headers.getFirst("X-Nexacreon-Delivery"), MAX_FIELD_CHARS));
        hook.put("timestamp", limit(headers.getFirst("X-Nexacreon-Timestamp"), MAX_FIELD_CHARS));
        hook.put("signature", limit(headers.getFirst("X-Nexacreon-Signature"), MAX_FIELD_CHARS));
        hook.put("body", body);
        synchronized (received) {
            received.addFirst(hook);
            while (received.size() > KEEP) {
                received.removeLast();
            }
        }
        log.info("SIM: aviso de la pasarela para {}: {} ({})", logSafe(store), logSafe(hook.get("event")),
                logSafe(hook.get("delivery")));
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        synchronized (received) {
            return List.copyOf(received);
        }
    }

    private static String limit(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    /** Evita que un valor recibido de afuera meta saltos de linea falsos en el registro. */
    private static String logSafe(Object value) {
        return value == null ? "" : String.valueOf(value).replaceAll("[\\r\\n\\t]", "_");
    }
}
