package bo.nexacreon.gateway.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import bo.nexacreon.gateway.payment.Payment;
import bo.nexacreon.gateway.payment.PaymentService;
import bo.nexacreon.gateway.provider.bank.BankProperties;
import bo.nexacreon.gateway.provider.bank.BankQrProvider;

/**
 * Recibe la notificacion del banco cuando se paga un QR.
 *
 * Campos esperados (segun integraciones existentes): QRId, VoucherId, Gloss,
 * sourceBankId, originName, TransactionDateTime, additionalData.
 * Solo QRId es obligatorio para nosotros: el estado real se confirma consultando
 * al banco (ver PaymentService.handleProviderNotification).
 */
@RestController
public class BankWebhookController {

    private static final Logger log = LoggerFactory.getLogger(BankWebhookController.class);

    private final PaymentService service;
    private final BankProperties props;

    public BankWebhookController(PaymentService service, BankProperties props) {
        this.service = service;
        this.props = props;
    }

    @PostMapping("/webhooks/bank")
    public ResponseEntity<Map<String, Object>> notify(@RequestBody Map<String, Object> payload,
                                                      @RequestHeader Map<String, String> headers) {
        if (!secretMatches(headers)) {
            log.warn("Webhook del banco rechazado: secreto invalido");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("ok", false, "message", "secreto invalido"));
        }

        String qrId = value(payload, "QRId");
        if (qrId.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", "falta QRId"));
        }
        String voucher = value(payload, "VoucherId");
        log.info("Webhook del banco recibido QRId={} VoucherId={} origen={}", qrId, voucher, value(payload, "originName"));

        Payment p = service.handleProviderNotification(BankQrProvider.CODE, qrId, voucher.isEmpty() ? null : voucher);
        return ResponseEntity.ok(Map.of("ok", true, "paymentId", p.getId().toString(), "status", p.getStatus().name()));
    }

    private boolean secretMatches(Map<String, String> headers) {
        String expected = props.webhookSecret();
        if (expected == null || expected.isBlank()) {
            return true; // sin secreto configurado (solo desarrollo)
        }
        String incoming = headers.entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(props.webhookSecretHeader()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse("");
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), incoming.getBytes(StandardCharsets.UTF_8));
    }

    /** Busca un campo sin distinguir mayusculas (QRId, qrId, qrid...). */
    private static String value(Map<String, Object> payload, String name) {
        return payload.entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(name) && e.getValue() != null)
                .map(e -> String.valueOf(e.getValue()).trim())
                .findFirst()
                .orElse("");
    }
}
