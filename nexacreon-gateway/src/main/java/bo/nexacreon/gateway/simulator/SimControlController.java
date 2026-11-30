package bo.nexacreon.gateway.simulator;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

/**
 * Controles del simulador (no existen en el banco real). Sirven para provocar
 * eventos durante las pruebas: pagar un QR, vencerlo, invalidar tokens. Permisos en SecurityConfig.
 */
@RestController
@RequestMapping("/sim")
@ConditionalOnSimulator
public class SimControlController {

    private static final Logger log = LoggerFactory.getLogger(SimControlController.class);

    private final SimBank bank;
    private final SimProperties props;
    private final RestClient http;

    public SimControlController(SimBank bank, SimProperties props, RestClient.Builder builder) {
        this.bank = bank;
        this.props = props;
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(java.time.Duration.ofSeconds(3));
        f.setReadTimeout(java.time.Duration.ofSeconds(10));
        this.http = builder.requestFactory(f).build();
    }

    @GetMapping("/qr")
    public List<Map<String, Object>> list() {
        return bank.all().stream()
                .sorted(Comparator.comparingLong((SimBank.SimQr q) -> q.id).reversed())
                .map(SimControlController::summary)
                .toList();
    }

    /**
     * Simula el pago del QR y envia el webhook a nexacreon.simulator.webhook-url.
     * Body opcional: {"originName": "...", "sourceBankId": 1001, "sendWebhook": true}
     */
    @PostMapping("/qr/{id}/pay")
    public Map<String, Object> pay(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> opts = body == null ? Map.of() : body;
        SimBank.SimQr qr = bank.pay(id);
        log.info("SIM: QR {} pagado, voucher {}", qr.id, qr.voucherId);

        Map<String, Object> result = new LinkedHashMap<>(summary(qr));
        boolean send = !"false".equalsIgnoreCase(String.valueOf(opts.getOrDefault("sendWebhook", "true")));
        result.put("webhook", send ? sendWebhook(qr, opts) : "no enviado (sendWebhook=false)");
        return result;
    }

    /** Reenvia el webhook de un QR ya pagado (para probar notificaciones repetidas). */
    @PostMapping("/qr/{id}/resend-webhook")
    public Map<String, Object> resend(@PathVariable long id) {
        SimBank.SimQr qr = bank.find(id).orElseThrow(() -> new IllegalArgumentException("QR no existe: " + id));
        return Map.of("webhook", sendWebhook(qr, Map.of()));
    }

    @PostMapping("/qr/{id}/expire")
    public Map<String, Object> expire(@PathVariable long id) {
        return summary(bank.expire(id));
    }

    @PostMapping("/tokens/revoke")
    public Map<String, Object> revokeTokens() {
        return Map.of("revoked", bank.revokeAllTokens());
    }

    private String sendWebhook(SimBank.SimQr qr, Map<String, Object> opts) {
        if (props.webhookUrl() == null || props.webhookUrl().isBlank()) {
            return "no enviado (nexacreon.simulator.webhook-url vacio)";
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("QRId", String.valueOf(qr.id));
        payload.put("Gloss", qr.gloss);
        payload.put("sourceBankId", opts.getOrDefault("sourceBankId", 1001));
        payload.put("originName", opts.getOrDefault("originName", "CLIENTE DE PRUEBA"));
        payload.put("VoucherId", qr.voucherId);
        payload.put("TransactionDateTime", qr.paidAt == null ? null : qr.paidAt.toString());
        payload.put("additionalData", qr.additionalData);
        try {
            String response = http.post()
                    .uri(props.webhookUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(h -> {
                        if (props.webhookSecret() != null && !props.webhookSecret().isBlank()) {
                            h.set(props.webhookSecretHeader(), props.webhookSecret());
                        }
                    })
                    .body(payload)
                    .exchange((req, res) -> res.getStatusCode().value() + " "
                            + new String(res.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            log.info("SIM: webhook QR {} -> {}", qr.id, response);
            return response;
        } catch (Exception e) {
            log.warn("SIM: no se pudo enviar el webhook a {}: {}", props.webhookUrl(), e.getMessage());
            return "error: " + e.getMessage();
        }
    }

    private static Map<String, Object> summary(SimBank.SimQr qr) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", qr.id);
        m.put("accountId", qr.accountId);
        m.put("destinationAccountId", qr.destinationAccountId);
        m.put("amount", qr.amount);
        m.put("currency", qr.currency);
        m.put("gloss", qr.gloss);
        m.put("additionalData", qr.additionalData);
        m.put("statusId", qr.statusId);
        m.put("cancelled", qr.cancelled);
        m.put("voucherId", qr.voucherId);
        m.put("expirationDate", qr.expirationDate.toString());
        m.put("paidAt", qr.paidAt == null ? null : qr.paidAt.toString());
        return m;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, Object>> notFound(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<Map<String, Object>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
