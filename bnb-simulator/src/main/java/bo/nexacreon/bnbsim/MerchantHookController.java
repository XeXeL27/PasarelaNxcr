package bo.nexacreon.bnbsim;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hace de "sistema del comercio" para probar los avisos automaticos de la pasarela: recibe los
 * avisos de las tiendas de prueba (ej. TIENDA 2 apunta a /sim/merchant-hooks/tienda-2) y guarda
 * los ultimos 50 en memoria para verlos en el panel (Simulador BNB). No existe en el banco real.
 */
@RestController
@RequestMapping("/sim/merchant-hooks")
public class MerchantHookController {

    private static final Logger log = LoggerFactory.getLogger(MerchantHookController.class);
    private static final int KEEP = 50;

    private final Deque<Map<String, Object>> received = new ArrayDeque<>();

    @PostMapping("/{tag}")
    public Map<String, Object> receive(@PathVariable String tag, @RequestHeader HttpHeaders headers,
                                       @RequestBody(required = false) String body) {
        Map<String, Object> hook = new LinkedHashMap<>();
        hook.put("receivedAt", Instant.now().toString());
        hook.put("store", tag);
        hook.put("event", headers.getFirst("X-Nexacreon-Event"));
        hook.put("delivery", headers.getFirst("X-Nexacreon-Delivery"));
        hook.put("timestamp", headers.getFirst("X-Nexacreon-Timestamp"));
        hook.put("signature", headers.getFirst("X-Nexacreon-Signature"));
        hook.put("body", body);
        synchronized (received) {
            received.addFirst(hook);
            while (received.size() > KEEP) {
                received.removeLast();
            }
        }
        log.info("SIM: aviso de la pasarela para {}: {} ({})", tag, hook.get("event"), hook.get("delivery"));
        return Map.of("ok", true);
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        synchronized (received) {
            return List.copyOf(received);
        }
    }
}
