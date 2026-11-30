package bo.nexacreon.gateway.notify;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import bo.nexacreon.gateway.api.dto.PaymentResponse;
import bo.nexacreon.gateway.common.BusinessRuleException;
import bo.nexacreon.gateway.common.NotFoundException;
import bo.nexacreon.gateway.merchant.Merchant;
import bo.nexacreon.gateway.merchant.MerchantRepository;
import bo.nexacreon.gateway.payment.Payment;
import bo.nexacreon.gateway.payment.PaymentStatus;

/**
 * Arma los avisos al sistema del comercio y los deja en la cola (tabla webhook_deliveries).
 * Se llama dentro de la transaccion que cambia el cobro: el aviso existe si y solo si el cambio
 * se guardo. El envio lo hace WebhookDispatcher.
 *
 * Eventos: payment.paid, payment.expired, payment.cancelled, payment.failed y test.ping.
 * Cuerpo: {"id": "<id del aviso>", "event": "...", "createdAt": "...", "data": {cobro}}
 */
@Service
public class MerchantNotifier {

    private static final Logger log = LoggerFactory.getLogger(MerchantNotifier.class);

    private final WebhookDeliveryRepository deliveries;
    private final MerchantRepository merchants;
    private final ObjectMapper json;
    private final Clock clock;

    public MerchantNotifier(WebhookDeliveryRepository deliveries, MerchantRepository merchants, ObjectMapper json,
                            Clock clock) {
        this.deliveries = deliveries;
        this.merchants = merchants;
        this.json = json;
        this.clock = clock;
    }

    /** El cobro cambio de estado: si el comercio tiene direccion de aviso, se encola. */
    @Transactional
    public void paymentChanged(Payment p) {
        String event = eventFor(p.getStatus());
        if (event == null) {
            return;
        }
        Merchant m = merchants.findById(p.getMerchantId()).orElse(null);
        if (m == null || m.getWebhookUrl() == null) {
            return;
        }
        WebhookDelivery d = enqueue(m.getId(), p.getId(), event, PaymentResponse.of(p, false));
        log.info("Aviso {} encolado para {} (cobro {})", event, m.getId(), p.getId());
        deliveries.save(d);
    }

    /** Aviso de prueba para que el comercio verifique su receptor y la firma. */
    @Transactional
    public WebhookDelivery ping(String merchantId) {
        Merchant m = merchants.findById(merchantId).orElseThrow(() -> new NotFoundException("Comercio no encontrado"));
        if (m.getWebhookUrl() == null) {
            throw new BusinessRuleException("webhookUrl", "Primero cargue la direccion de aviso");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("merchantId", m.getId());
        data.put("message", "Aviso de prueba de Nexacreon. Si lo recibe y la firma es valida, la integracion funciona.");
        return deliveries.save(enqueue(m.getId(), null, "test.ping", data));
    }

    @Transactional(readOnly = true)
    public List<WebhookDelivery> recent(String merchantId) {
        return deliveries.findTop30ByMerchantIdOrderByCreatedAtDesc(merchantId);
    }

    @Transactional
    public WebhookDelivery retry(String merchantId, UUID deliveryId) {
        WebhookDelivery d = deliveries.findByIdAndMerchantId(deliveryId, merchantId)
                .orElseThrow(() -> new NotFoundException("Aviso no encontrado"));
        if (d.getStatus() == WebhookStatus.DELIVERED) {
            throw new BusinessRuleException("Ese aviso ya fue entregado");
        }
        d.retryNow(Instant.now(clock));
        return d;
    }

    static String eventFor(PaymentStatus status) {
        return switch (status) {
            case PAID -> "payment.paid";
            case EXPIRED -> "payment.expired";
            case CANCELLED -> "payment.cancelled";
            case FAILED -> "payment.failed";
            default -> null;
        };
    }

    private WebhookDelivery enqueue(String merchantId, UUID paymentId, String event, Object data) {
        Instant now = Instant.now(clock);
        UUID id = UUID.randomUUID();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", id.toString());
        body.put("event", event);
        body.put("createdAt", now.toString());
        body.put("data", data);
        try {
            return new WebhookDelivery(id, merchantId, paymentId, event, json.writeValueAsString(body), now);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo armar el aviso", e);
        }
    }
}
